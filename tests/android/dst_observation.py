"""Read-only observations of synthetic DST fixtures on disposable CI emulators.
No application hooks, server restart, retries, or functional verdicts.
"""
import base64
import contextlib
import hashlib
import json
import os
from pathlib import Path
import re
import shlex
import socket
import time

from reboot_observation import SERIAL_RE, UUID_RE, _request, utc

FILE_LIMIT = 16 * 1024
WIRE_LIMIT = 160 * 1024
UI_LIMIT = 128 * 1024
CHECKPOINT_TIMEOUT = 1.5
CASE_BUDGET = 9.0
CASE_LIMIT = 2 * 1024 * 1024
FILES = tuple(name + suffix for name in (
    'files/organiser/entries.properties', 'shared_prefs/relay.xml',
    'shared_prefs/ordinary_reminder_alarm.xml') for suffix in ('', '.bak'))
PHASES = ('after-force-stop', 'fixture-written', 'after-start', 'before-save',
          'after-save-tap', 'warning-result')


def guest_command():
    # Fixed paths only. No user-controlled input, writes, or app launch.
    # A false -e is merely not observed, not proof of absence. Stat before/after
    # and a full-length read reduce ambiguity but cannot prove atomic snapshots.
    blocks = []
    for path in FILES:
        q = shlex.quote(path)
        blocks.append(f'''printf 'FILE {path}\\n'
if [ -e {q} ]; then
  printf 'BEFORE '; stat -c '%s %Y' {q} || printf 'unavailable\\n'
  printf 'DATA\\n'; head -c {FILE_LIMIT + 1} {q} | base64
  printf 'AFTER '; stat -c '%s %Y' {q} || printf 'unavailable\\n'
else printf 'NOT_OBSERVED\\n'; fi
printf 'END\\n' ''')
    script = '\n'.join(blocks) + "\nprintf 'DONE\\n'"
    return ("printf 'ZONE '; getprop persist.sys.timezone; "
            "printf 'PID '; pidof org.relay.home || printf '\\n'; "
            "run-as org.relay.home sh -c " + shlex.quote(script))


def parse_wire(raw):
    """Reject partial/malformed framing. No interpretation of app state here."""
    if len(raw) > WIRE_LIMIT:
        raise ValueError('wire limit')
    lines = raw.decode('ascii').splitlines()
    if len(lines) < 3 or not lines[0].startswith('ZONE ') or not lines[1].startswith('PID ') or lines[-1] != 'DONE':
        raise ValueError('incomplete framing')
    result = {'zone': lines[0][5:][:100], 'pid': lines[1][4:][:100], 'files': {}}
    idx = 2
    for path in FILES:
        if idx >= len(lines) or lines[idx] != 'FILE ' + path:
            raise ValueError('unexpected path')
        idx += 1
        if lines[idx] == 'NOT_OBSERVED':
            row = {'state': 'not-observed'}
            idx += 1
        else:
            before = lines[idx]
            if not before.startswith('BEFORE ') or lines[idx+1] != 'DATA':
                raise ValueError('metadata framing')
            idx += 2
            data = []
            while idx < len(lines) and not lines[idx].startswith('AFTER '):
                data.append(lines[idx]); idx += 1
            if idx >= len(lines):
                raise ValueError('missing after metadata')
            after = lines[idx]; idx += 1
            content = base64.b64decode(''.join(data), validate=True)
            match1 = re.fullmatch(r'BEFORE (\d+) (-?\d+)', before)
            match2 = re.fullmatch(r'AFTER (\d+) (-?\d+)', after)
            row = {'before': before[7:], 'after': after[6:], 'bytes_read': len(content)}
            if len(content) > FILE_LIMIT:
                row['state'] = 'truncated'
            elif not match1 or not match2 or match1.groups() != match2.groups() or int(match1[1]) != len(content):
                row['state'] = 'incomplete-or-changing'
            else:
                row.update(state='read', sha256=hashlib.sha256(content).hexdigest(),
                           base64=base64.b64encode(content).decode('ascii'))
        if idx >= len(lines) or lines[idx] != 'END':
            raise ValueError('missing end marker')
        idx += 1
        result['files'][path] = row
    if idx != len(lines)-1:
        raise ValueError('extra output')
    return result


def snapshot(serial, timeout=CHECKPOINT_TIMEOUT):
    if not SERIAL_RE.fullmatch(serial):
        return {'unavailable': 'invalid serial'}
    if (os.environ.get('ADB_SERVER_SOCKET', '') not in ('', 'tcp:localhost:5037', 'tcp:127.0.0.1:5037')
            or os.environ.get('ANDROID_ADB_SERVER_PORT', '5037') not in ('', '5037')
            or os.environ.get('ANDROID_ADB_SERVER_ADDRESS', '') not in ('', 'localhost', '127.0.0.1')):
        return {'unavailable': 'non-default ADB server'}
    deadline = time.monotonic() + timeout
    try:
        with socket.create_connection(('127.0.0.1', 5037), timeout=timeout) as sock:
            _request(sock, 'host:transport:' + serial, deadline)
            _request(sock, 'shell:' + guest_command(), deadline)
            raw = bytearray()
            while True:
                remaining = deadline - time.monotonic()
                if remaining <= 0:
                    raise TimeoutError()
                sock.settimeout(remaining)
                chunk = sock.recv(min(8192, WIRE_LIMIT + 1 - len(raw)))
                if not chunk:
                    break
                raw.extend(chunk)
                if len(raw) > WIRE_LIMIT:
                    return {'unavailable': 'wire limit'}
            return parse_wire(raw)
    except Exception as exc:
        return {'unavailable': type(exc).__name__}


class DstObservation:
    def __init__(self, serial, api, case, record_id, original, edited, mark,
                 directory=Path('build/reminder-observation'), ui_path=Path('build/reminder-smoke/last-ui.xml')):
        self.serial, self.api, self.case, self.record_id = serial, api, case, record_id
        self.expected = {'original': original, 'edited': edited, 'mark': mark}
        self.directory, self.ui_path = Path(directory), Path(ui_path)
        self.elapsed = 0.0
        self.seen = set()

    def checkpoint(self, phase, outcome=None):
        start = time.monotonic()
        try:
            if (self.case not in ('gap','overlap') or not UUID_RE.fullmatch(self.record_id)
                    or phase not in PHASES or phase in self.seen):
                return
            self.seen.add(phase)
            remaining = min(CHECKPOINT_TIMEOUT, CASE_BUDGET - self.elapsed)
            data = snapshot(self.serial, remaining) if remaining > 0 else {'unavailable': 'case time budget'}
            record = {'utc': utc(), 'monotonic_ns': time.monotonic_ns(), 'api': self.api,
                      'serial': self.serial, 'case': self.case, 'phase': phase, 'outcome': outcome,
                      'record_id': self.record_id, 'expected': self.expected, 'data': data,
                      'run_id': os.environ.get('GITHUB_RUN_ID','unknown')[:40],
                      'attempt': os.environ.get('GITHUB_RUN_ATTEMPT','unknown')[:20],
                      'revision': os.environ.get('GITHUB_SHA','unknown')[:64]}
            # Copy the existing UI dump; never make an extra UI interaction.
            if phase in ('before-save','warning-result'):
                try:
                    with self.ui_path.open('rb') as f:
                        raw = f.read(UI_LIMIT+1)
                    if len(raw) <= UI_LIMIT:
                        record['last_ui'] = {'source': 'existing dump; may be stale',
                                             'sha256': hashlib.sha256(raw).hexdigest(),
                                             'base64': base64.b64encode(raw).decode('ascii')}
                    else:
                        record['last_ui'] = {'unavailable': 'size'}
                except Exception as exc:
                    record['last_ui'] = {'unavailable': type(exc).__name__}
            line = (json.dumps(record, sort_keys=True, ensure_ascii=True) + '\n').encode()
            self.directory.mkdir(parents=True, exist_ok=True)
            path = self.directory / ('dst-' + self.case + '-checkpoints.jsonl')
            with path.open('ab') as f:
                if f.tell() + len(line) <= CASE_LIMIT:
                    f.write(line)
        except Exception:
            # Diagnostic failure is deliberately not a test failure or success.
            pass
        finally:
            self.elapsed += max(0.0, time.monotonic() - start)

    @contextlib.contextmanager
    def warning_result(self):
        try:
            yield
        except BaseException as exc:
            self.checkpoint('warning-result', type(exc).__name__)
            raise
        else:
            self.checkpoint('warning-result', 'returned')
