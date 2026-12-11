"""Passive timing of existing commands on disposable CI emulators only.
No command output, arguments, guest probes, retries or functional verdicts.
"""
from collections import deque
import json
import os
from pathlib import Path
import subprocess
import sys
import time

from reboot_observation import (SERIAL_RE, append_record, host_snapshot,
                                isolated_snapshot, utc)

COMMAND_COUNT = 512
COMMAND_LIMIT = 128 * 1024
SAMPLE_LIMIT = 256 * 1024
SUMMARY_LIMIT = 64 * 1024
FAILURE_LIMIT = 16 * 1024
SAMPLE_COUNT = 24
SAMPLE_INTERVAL = 5


def operation(args):
    # Only fixed labels, never arguments or command output.
    if not args or args[0] != 'shell':
        return 'other'
    a = args[1:]
    if a[:2] == ('dumpsys', 'notification'):
        return 'notification-query'
    if a[:2] == ('dumpsys', 'alarm'):
        return 'alarm-query'
    if a[:2] == ('dumpsys', 'deviceidle'):
        return {'force-idle': 'idle-force', 'unforce': 'idle-unforce',
                'enable': 'idle-enable'}.get(a[2] if len(a) > 2 else '', 'idle-query')
    if a[:2] == ('dumpsys', 'battery'):
        return {'reset': 'battery-reset', 'unplug': 'battery-unplug'}.get(a[2] if len(a) > 2 else '', 'battery-other')
    if a[:3] == ('run-as', 'org.relay.home', 'cat') and a[3:] == ('shared_prefs/ordinary_reminder_alarm.xml',):
        return 'scheduler-state'
    if a[:1] == ('date',):
        return 'guest-clock'
    if a[:1] == ('am',):
        return 'activity-manager'
    if a[:1] == ('input',):
        return 'input'
    if a[:1] in (('run-as',), ('-T',)):
        return 'fixture-io'
    return 'shell-other'


def outcome(exc):
    if exc is None:
        return 'returned'
    if isinstance(exc, subprocess.TimeoutExpired):
        return 'timeout'
    if isinstance(exc, subprocess.CalledProcessError):
        return 'command-error'
    if not isinstance(exc, Exception):
        return 'interrupted'
    return 'other-error'


def provenance(serial, api):
    return {'serial': serial, 'api': api, 'utc': utc(),
            'run_id': os.environ.get('GITHUB_RUN_ID', 'unknown')[:40],
            'attempt': os.environ.get('GITHUB_RUN_ATTEMPT', 'unknown')[:20],
            'revision': os.environ.get('GITHUB_SHA', 'unknown')[:64]}


def sample_loop(serial, api, directory):
    # Same read-only host snapshot as the existing reboot observer.
    origin = time.monotonic()
    for index in range(SAMPLE_COUNT):
        time.sleep(SAMPLE_INTERVAL)
        if time.monotonic() > origin + SAMPLE_COUNT * SAMPLE_INTERVAL + 0.1:
            break
        try:
            host = host_snapshot(serial)
        except Exception:
            host = {'unavailable': 'snapshot error'}
        if not append_record(Path(directory) / 'preboot-host-samples.jsonl', SAMPLE_LIMIT,
                             {**provenance(serial, api), 'index': index,
                              'monotonic_ns': time.monotonic_ns(), 'host': host}):
            break


class PrebootObservation:
    def __init__(self, serial, api, directory=Path('build/reminder-observation')):
        self.serial, self.api, self.directory = serial, api, Path(directory)
        self.enabled = bool(SERIAL_RE.fullmatch(serial)) and api in (29, 35)
        self.active = False
        self.rows = deque(maxlen=COMMAND_COUNT)
        self.count = 0
        self.lost = 0
        self.sampler = None
        self.start_ns = None
        self.sampler_result = 'not-started'

    def record(self, filename, cap, **fields):
        return append_record(self.directory / filename, cap,
                             {**provenance(self.serial, self.api), **fields})

    def __enter__(self):
        if self.enabled:
            try:
                self.active = True
                self.start_ns = time.monotonic_ns()
                self.record('preboot-summary.jsonl', SUMMARY_LIMIT, phase='start',
                            monotonic_ns=self.start_ns, host=isolated_snapshot(self.serial))
                self.directory.mkdir(parents=True, exist_ok=True)
                self.sampler = subprocess.Popen([sys.executable, str(Path(__file__).resolve()),
                                                '--sample', self.serial, str(self.api), str(self.directory)],
                                               stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                                               stderr=subprocess.DEVNULL)
                self.sampler_result = 'started'
            except Exception:
                self.sampler_result = 'start-unavailable'
        return self

    def call(self, fn, args):
        # Call the original function exactly once. Observation failures cannot
        # affect its result or replace its exception. No output is retained.
        if not self.active:
            return fn()
        try:
            start = time.monotonic_ns()
        except Exception:
            self.lost += 1
            return fn()
        error = None
        try:
            return fn()
        except BaseException as exc:
            error = exc
            raise
        finally:
            try:
                end = time.monotonic_ns()
                self.rows.append({'index': self.count, 'operation': operation(args),
                                  'start_ns': start, 'end_ns': end,
                                  'elapsed_ns': max(0, end-start), 'outcome': outcome(error)})
                self.count += 1
            except Exception:
                self.lost += 1

    def stop_sampler(self):
        p = self.sampler
        if p is None:
            return
        try:
            if p.poll() is None:
                try:
                    p.terminate()
                except ProcessLookupError:
                    pass
            try:
                p.wait(timeout=0.3)
            except subprocess.TimeoutExpired:
                try:
                    p.kill()
                except ProcessLookupError:
                    pass
                p.wait(timeout=0.3)
            self.sampler_result = 'reaped'
            self.sampler = None
        except Exception:
            self.sampler_result = 'stop-unverified'

    def flush(self, result):
        # The final failure classification has a separate budget, even if
        # command samples overflow or are not writable.
        if result != 'returned':
            self.record('preboot-failure.jsonl', FAILURE_LIMIT, phase='scope-failed',
                        outcome=result, recorded=self.count, lost=self.lost)
        self.stop_sampler()
        written = 0
        try:
            path = self.directory / 'preboot-commands.jsonl'
            with path.open('ab') as f:
                for row in self.rows:
                    raw = (json.dumps(row, sort_keys=True) + '\n').encode('ascii')
                    if f.tell() + len(raw) > COMMAND_LIMIT:
                        break
                    f.write(raw)
                    written += 1
        except Exception:
            pass
        self.record('preboot-summary.jsonl', SUMMARY_LIMIT, phase='end',
                    monotonic_ns=time.monotonic_ns(), scope_outcome=result,
                    recorded=self.count, written=written, ring_dropped=self.count-len(self.rows),
                    write_omitted=len(self.rows)-written, timing_lost=self.lost,
                    sample_limit=SAMPLE_COUNT, sample_interval_seconds=SAMPLE_INTERVAL,
                    nominal_sampling_window_exceeded=(self.start_ns is not None and
                        time.monotonic_ns()-self.start_ns > SAMPLE_COUNT*SAMPLE_INTERVAL*1_000_000_000),
                    sampler=self.sampler_result, host=isolated_snapshot(self.serial))

    def __exit__(self, exc_type, exc, tb):
        self.active = False
        if self.enabled:
            try:
                self.flush(outcome(exc))
            except Exception:
                # Still attempt to reap if logging itself fails.
                try:
                    self.stop_sampler()
                except Exception:
                    pass
        return False


if __name__ == '__main__':
    if len(sys.argv) == 5 and sys.argv[1] == '--sample' and SERIAL_RE.fullmatch(sys.argv[2]) and sys.argv[3] in ('29', '35'):
        sample_loop(sys.argv[2], int(sys.argv[3]), sys.argv[4])
    else:
        raise SystemExit(2)
