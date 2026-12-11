"""Best-effort, test-only observation. Never recovers, retries or asserts.
Host samples never call adb. The optional guest query uses an already running
local ADB server directly, so cannot auto-start or restart that server.
"""
import contextlib
import datetime
import json
import os
from pathlib import Path
import re
import socket
import subprocess
import sys
import time

LIMIT = 256 * 1024
EVENT_LIMIT = 64 * 1024
SAMPLE_LIMIT = 128 * 1024
FAILURE_LIMIT = 64 * 1024
RECORD_LIMIT = 12 * 1024
PROBE_TIMEOUT = 1.0
SAMPLE_INTERVAL = 5
SAMPLE_COUNT = 12
SERIAL_RE = re.compile(r"emulator-[0-9]{1,5}\Z")
UUID_RE = re.compile(r"[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\Z")


def read_text(path, limit=8192):
    try:
        with open(path, "r", encoding="utf-8", errors="replace") as f:
            return f.read(limit)
    except OSError:
        return None


def utc():
    return datetime.datetime.now(datetime.timezone.utc).isoformat()


def append_record(path, cap, record):
    """Single writer per file; reserve a different file for failures."""
    try:
        path = Path(path)
        path.parent.mkdir(parents=True, exist_ok=True)
        raw = (json.dumps(record, sort_keys=True, ensure_ascii=True) + "\n").encode()
        if len(raw) > RECORD_LIMIT:
            raw = (json.dumps({k: v for k, v in record.items() if k != "host"} |
                              {"host": {"unavailable": "record limit"}}) + "\n").encode()
        if len(raw) > RECORD_LIMIT:
            return False
        with path.open("ab") as f:
            if f.tell() + len(raw) > cap:
                return False
            f.write(raw)
        return True
    except Exception:
        return False


def selected_lines(path, keys):
    s = read_text(path)
    if s is None:
        return None
    return [line for line in s.splitlines() if line.split(":", 1)[0].split(" ", 1)[0] in keys][:24]


def process_snapshot(proc=Path("/proc")):
    rows = []
    membership = read_text(proc / "self/cgroup")
    try:
        entries = sorted((p for p in proc.iterdir() if p.name.isdigit()), key=lambda p: int(p.name))
        for p in entries:
            comm = (read_text(p / "comm", 64) or "").strip()
            if comm != "adb" and not comm.startswith(("qemu-system", "emulator")):
                continue
            stat = read_text(p / "stat", 4096)
            row = {"pid": int(p.name), "comm": comm[:64]}
            if stat and ") " in stat:
                fields = stat.rsplit(") ", 1)[1].split()  # starts at field 3
                try:
                    row.update(state=fields[0], parent=int(fields[1]), user_ticks=int(fields[11]),
                               system_ticks=int(fields[12]), threads=int(fields[17]),
                               start_ticks=int(fields[19]), rss_pages=int(fields[21]))
                except (ValueError, IndexError):
                    row["stat_unavailable"] = True
            else:
                row["stat_unavailable"] = True
            wchan = read_text(p / "wchan", 96)
            row["wchan"] = wchan.strip() if wchan is not None else None
            group = read_text(p / "cgroup")
            row["same_cgroup_as_observer"] = group == membership if group is not None and membership is not None else None
            rows.append(row)
            if len(rows) >= 24:
                return {"processes": rows, "truncated": True}
        return {"processes": rows, "truncated": False}
    except OSError:
        return {"processes": None, "unavailable": "proc access"}


def tcp_snapshot(serial, proc=Path("/proc")):
    ports = {5037, int(serial.split("-")[1]), int(serial.split("-")[1]) + 1}
    out = {}
    for name in ("tcp", "tcp6"):
        raw = read_text(proc / "net" / name, 128 * 1024)
        if raw is None:
            out[name] = None
            continue
        counts = {}
        for line in raw.splitlines()[1:]:
            parts = line.split()
            try:
                for side, field in (("local", parts[1]), ("remote", parts[2])):
                    port = int(field.rsplit(":", 1)[1], 16)
                    if port in ports:
                        key = f"{side}:{port}:{parts[3]}"
                        counts[key] = counts.get(key, 0) + 1
            except (IndexError, ValueError):
                continue
        out[name] = {"counts": counts, "possibly_truncated": len(raw) >= 128 * 1024}
    return out


def cgroup_snapshot(proc=Path("/proc")):
    """Resolve visible mounts, including non-root mount roots; no guessed limits."""
    membership = read_text(proc / "self/cgroup")
    mounts = read_text(proc / "self/mountinfo", 65536)
    if membership is None or mounts is None:
        return {"unavailable": "cgroup metadata"}
    groups = {}
    for line in membership.splitlines():
        fields = line.split(":", 2)
        if len(fields) == 3:
            for controller in fields[1].split(","):
                groups[controller] = fields[2]
    out = {}
    for line in mounts.splitlines():
        try:
            left, right = line.split(" - ", 1)
            fields, fs = left.split(), right.split()
            if fs[0] not in ("cgroup", "cgroup2"):
                continue
            root, mount = fields[3:5]
            # Unusual escaped mount paths are explicitly unsupported rather than guessed.
            if "\\" in root or "\\" in mount:
                continue
            controllers = [""] if fs[0] == "cgroup2" else fs[2].split(",")
            for controller in controllers:
                if controller not in ("", "cpu", "cpuacct", "memory", "pids") or controller not in groups:
                    continue
                rel = Path(groups[controller]).relative_to(Path(root))
                if ".." in rel.parts:
                    continue
                target = Path(mount) / rel
                names = ("cpu.max", "cpu.stat", "memory.max", "memory.current", "memory.events", "pids.current", "pids.max") if controller == "" else {
                    "cpu": ("cpu.cfs_quota_us", "cpu.cfs_period_us", "cpu.stat"),
                    "cpuacct": ("cpuacct.usage",), "memory": ("memory.limit_in_bytes", "memory.usage_in_bytes", "memory.failcnt"),
                    "pids": ("pids.current", "pids.max")}[controller]
                out[controller or "v2"] = {name: read_text(target / name, 1024) for name in names}
        except (ValueError, IndexError, OSError):
            continue
    return out or {"unavailable": "no accessible matching controller mount"}


def host_snapshot(serial):
    if not SERIAL_RE.fullmatch(serial):
        return {"unavailable": "invalid serial"}
    disk = os.statvfs(".")
    return {"utc": utc(), "monotonic_ns": time.monotonic_ns(),
            "processes": process_snapshot(), "tcp": tcp_snapshot(serial),
            "memory": selected_lines("/proc/meminfo", {"MemTotal", "MemAvailable", "SwapTotal", "SwapFree"}),
            "cpu": selected_lines("/proc/stat", {"cpu", "procs_running", "procs_blocked"}),
            "pressure": {k: read_text("/proc/pressure/" + k, 512) for k in ("cpu", "memory", "io")},
            "cgroup": cgroup_snapshot(), "disk_available_bytes": disk.f_bavail * disk.f_frsize}


def isolated_snapshot(serial):
    try:
        result = subprocess.run([sys.executable, str(Path(__file__).resolve()), "--snapshot", serial],
                                timeout=PROBE_TIMEOUT, capture_output=True, check=True)
        if len(result.stdout) > RECORD_LIMIT:
            return {"unavailable": "snapshot size"}
        return json.loads(result.stdout)
    except Exception as exc:
        return {"unavailable": type(exc).__name__}


def sample_loop(serial, directory, api):
    # Separate process and file; killed/reaped by the caller on command completion.
    for index in range(SAMPLE_COUNT):
        time.sleep(SAMPLE_INTERVAL)
        try:
            data = host_snapshot(serial)
        except Exception as exc:
            data = {"unavailable": type(exc).__name__}
        if not append_record(Path(directory) / "reboot-host-samples.jsonl", SAMPLE_LIMIT,
                             {"phase": "reboot-host-sample", "index": index, "utc": utc(),
                              "monotonic_ns": time.monotonic_ns(), "host": data,
                              "serial": serial, "api": api,
                              "run_id": os.environ.get("GITHUB_RUN_ID", "unknown")[:40],
                              "attempt": os.environ.get("GITHUB_RUN_ATTEMPT", "unknown")[:20],
                              "revision": os.environ.get("GITHUB_SHA", "unknown")[:64]}):
            break


def _receive(sock, length, deadline):
    result = bytearray()
    while len(result) < length:
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            raise TimeoutError()
        sock.settimeout(remaining)
        data = sock.recv(length - len(result))
        if not data:
            raise EOFError()
        result.extend(data)
    return bytes(result)


def _request(sock, command, deadline):
    wire = command.encode("ascii")
    remaining = deadline - time.monotonic()
    if remaining <= 0:
        raise TimeoutError()
    sock.settimeout(remaining)
    sock.sendall(f"{len(wire):04x}".encode("ascii") + wire)
    if _receive(sock, 4, deadline) != b"OKAY":
        raise OSError("ADB service unavailable")


def boot_identity(serial, timeout=1.5):
    """Fixed read-only service on existing local ADB server; no adb subprocess."""
    if not SERIAL_RE.fullmatch(serial):
        return {"unavailable": "invalid serial"}
    if os.environ.get("ADB_SERVER_SOCKET", "") not in ("", "tcp:localhost:5037", "tcp:127.0.0.1:5037") or os.environ.get("ANDROID_ADB_SERVER_PORT", "5037") not in ("", "5037") or os.environ.get("ANDROID_ADB_SERVER_ADDRESS", "") not in ("", "localhost", "127.0.0.1"):
        return {"unavailable": "non-default ADB server"}
    deadline = time.monotonic() + timeout
    try:
        with socket.create_connection(("127.0.0.1", 5037), timeout=timeout) as sock:
            _request(sock, "host:transport:" + serial, deadline)
            _request(sock, "shell:cat /proc/sys/kernel/random/boot_id; cat /proc/uptime", deadline)
            raw = bytearray()
            while len(raw) < 256:
                remaining = deadline - time.monotonic()
                if remaining <= 0:
                    raise TimeoutError()
                sock.settimeout(remaining)
                chunk = sock.recv(256 - len(raw))
                if not chunk:
                    break
                raw.extend(chunk)
            lines = raw.decode("ascii").splitlines()
            if len(lines) != 2 or not UUID_RE.fullmatch(lines[0].strip()) or not re.fullmatch(r"\d+(?:\.\d+)? \d+(?:\.\d+)?", lines[1].strip()):
                return {"unavailable": "invalid guest identity response"}
            return {"boot_id": lines[0].strip(), "uptime_seconds": float(lines[1].split()[0])}
    except Exception as exc:
        return {"unavailable": type(exc).__name__}


class RebootObservation:
    def __init__(self, serial, api, directory=Path("build/reminder-observation")):
        self.serial, self.api, self.directory = serial, api, Path(directory)
        self.overhead = 0.0
        self.sampler = None
        self.enabled = bool(SERIAL_RE.fullmatch(serial))

    def _record(self, phase, status, failure=False, **extra):
        if not self.enabled:
            return
        record = {"utc": utc(), "monotonic_ns": time.monotonic_ns(), "phase": phase,
                  "status": status, "serial": self.serial, "api": self.api,
                  "run_id": os.environ.get("GITHUB_RUN_ID", "unknown")[:40],
                  "attempt": os.environ.get("GITHUB_RUN_ATTEMPT", "unknown")[:20],
                  "revision": os.environ.get("GITHUB_SHA", "unknown")[:64], **extra}
        name, cap = ("reboot-failure.jsonl", FAILURE_LIMIT) if failure else ("reboot-events.jsonl", EVENT_LIMIT)
        if not append_record(self.directory / name, cap, record):
            print("Reboot observation unavailable: record not written", file=sys.stderr, flush=True)

    def _safe(self, fn, *args, **kwargs):
        start = time.monotonic()
        try:
            if self.enabled:
                return fn(*args, **kwargs)
        except Exception as exc:
            try:
                print("Reboot observation unavailable: " + type(exc).__name__, file=sys.stderr, flush=True)
            except Exception:
                pass
        finally:
            self.overhead += time.monotonic() - start

    def _before_reboot(self):
        self._record("reboot-host-before", "observation", host=isolated_snapshot(self.serial))
        self.directory.mkdir(parents=True, exist_ok=True)
        self.sampler = subprocess.Popen([sys.executable, str(Path(__file__).resolve()), "--sample", self.serial, str(self.directory), str(self.api)],
                                        stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def _stop_sampler(self):
        p = self.sampler
        self.sampler = None
        if p is None:
            return
        running = p.poll() is None
        if running:
            p.terminate()
        try:
            result = p.wait(timeout=0.3)
        except subprocess.TimeoutExpired:
            p.kill()
            result = p.wait(timeout=0.3)
        self._record("sampler-stop", "observation", was_running=running, returncode=result)

    def _failure(self, label, exc, elapsed):
        # First preserve original error classification, then host snapshot, before cleanup.
        detail = {}
        if isinstance(exc, subprocess.TimeoutExpired):
            detail["command_timeout_seconds"] = exc.timeout
        if isinstance(exc, subprocess.CalledProcessError):
            detail["returncode"] = exc.returncode
        self._record(label, "failed", failure=True, error_type=type(exc).__name__, elapsed_seconds=elapsed, **detail)
        self._record(label + "-host-failure", "observation", failure=True, host=isolated_snapshot(self.serial))

    @contextlib.contextmanager
    def phase(self, label):
        if label == "reboot":
            self._safe(self._before_reboot)
        self._safe(self._record, label, "start")
        start = time.monotonic()
        try:
            yield
        except BaseException as exc:
            elapsed = time.monotonic() - start
            if label == "reboot":
                self._safe(self._stop_sampler)
            # Record ordinary errors; never mask cancellation or original exceptions.
            if isinstance(exc, Exception):
                self._safe(self._failure, label, exc, elapsed)
            self._safe(self._record, "observer-overhead", "observation", failure=True, seconds=self.overhead)
            raise
        else:
            elapsed = time.monotonic() - start
            if label == "reboot":
                self._safe(self._stop_sampler)
            self._safe(self._record, label, "returned", elapsed_seconds=elapsed)
            if label == "reboot":
                self._safe(lambda: self._record("reboot-host-after", "observation", host=isolated_snapshot(self.serial)))

    def postboot(self):
        def collect():
            ready = read_text(self.directory / "emulator-ready.txt", 32768) or ""
            pre = re.findall(r"^guest_boot_id=([0-9a-f-]+)$", ready, re.M)
            before = pre[0] if len(pre) == 1 and UUID_RE.fullmatch(pre[0]) else None
            after = boot_identity(self.serial)
            observed = after.get("boot_id")
            comparison = ("changed" if before != observed else "unchanged-contradiction") if before and observed else "unavailable"
            self._record("boot-identity", "observation", before=before, after=after, comparison=comparison)
            if comparison == "unchanged-contradiction":
                print("Reboot observation: boot identity unchanged; review required (original assertions unchanged)", flush=True)
        self._safe(collect)
        self._safe(self._record, "observer-overhead", "observation", seconds=self.overhead)


if __name__ == "__main__":
    if len(sys.argv) == 3 and sys.argv[1] == "--snapshot":
        print(json.dumps(host_snapshot(sys.argv[2])))
    elif len(sys.argv) == 5 and sys.argv[1] == "--sample" and SERIAL_RE.fullmatch(sys.argv[2]) and sys.argv[4] in ("29", "35"):
        sample_loop(sys.argv[2], sys.argv[3], int(sys.argv[4]))
    else:
        raise SystemExit(2)
