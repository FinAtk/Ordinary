"""Offline tests: no device access or CI triggers."""
import base64
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import os
import socket
import time

import dst_observation as d

ID='12345678-1234-1234-1234-123456789abc'

def wire(data=b'hello', *, before=None, after=None, missing=False):
    out=['ZONE America/New_York','PID 42']
    for i,p in enumerate(d.FILES):
        out.append('FILE '+p)
        if i or missing:
            out.append('NOT_OBSERVED')
        else:
            out.extend(['BEFORE '+(before or f'{len(data)} 1'),'DATA',base64.b64encode(data).decode(), 'AFTER '+(after or f'{len(data)} 1')])
        out.append('END')
    return ('\n'.join(out+['DONE'])+'\n').encode()

class WireTests(unittest.TestCase):
    def test_full(self):
        row=d.parse_wire(wire())['files'][d.FILES[0]]
        self.assertEqual(row['state'],'read');self.assertEqual(row['sha256'],hashlib.sha256(b'hello').hexdigest())
    def test_empty(self):self.assertEqual(d.parse_wire(wire(b''))['files'][d.FILES[0]]['state'],'read')
    def test_missing(self):self.assertEqual(d.parse_wire(wire(missing=True))['files'][d.FILES[0]]['state'],'not-observed')
    def test_truncated(self):self.assertEqual(d.parse_wire(wire(b'x'*(d.FILE_LIMIT+1)))['files'][d.FILES[0]]['state'],'truncated')
    def test_boundary(self):self.assertEqual(d.parse_wire(wire(b'x'*d.FILE_LIMIT))['files'][d.FILES[0]]['state'],'read')
    def test_changed(self):self.assertEqual(d.parse_wire(wire(after='5 2'))['files'][d.FILES[0]]['state'],'incomplete-or-changing')
    def test_short(self):self.assertEqual(d.parse_wire(wire(before='7 1',after='7 1'))['files'][d.FILES[0]]['state'],'incomplete-or-changing')
    def test_metadata_unknown(self):self.assertEqual(d.parse_wire(wire(before='unavailable'))['files'][d.FILES[0]]['state'],'incomplete-or-changing')
    def test_missing_done(self):
        with self.assertRaises(ValueError):d.parse_wire(wire()[:-5])
    def test_wrong_path(self):
        with self.assertRaises(ValueError):d.parse_wire(wire().replace(d.FILES[0].encode(),b'other'))
    def test_wire_limit(self):
        with self.assertRaises(ValueError):d.parse_wire(b'x'*(d.WIRE_LIMIT+1))
    def test_bad_base64(self):
        with self.assertRaises(ValueError):d.parse_wire(wire().replace(b'aGVsbG8=',b'bad!'))
    def test_extra_output(self):
        with self.assertRaises(ValueError):d.parse_wire(wire().replace(b'DONE',b'extra\nDONE'))
    def test_shell_fixture(self):
        # Execute the fixed command against a disposable local directory with fake Android tools.
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);bin=root/'bin';bin.mkdir()
            for name,body in {'getprop':'printf "America/New_York\\n"','pidof':'printf "42\\n"','run-as':'shift; exec "$@"'}.items():
                p=bin/name;p.write_text('#!/bin/sh\n'+body+'\n');p.chmod(0o755)
            path=root/d.FILES[0];path.parent.mkdir(parents=True);path.write_bytes(b'synthetic\n')
            ledger=root/d.FILES[5];ledger.parent.mkdir(parents=True);ledger.write_bytes(b'backup\n')
            result=subprocess.run(['sh','-c',d.guest_command()],cwd=root,env={**os.environ,'PATH':str(bin)+':'+os.environ['PATH']},capture_output=True,check=True,timeout=2)
            rows=d.parse_wire(result.stdout)['files'];self.assertEqual(base64.b64decode(rows[d.FILES[0]]['base64']),b'synthetic\n');self.assertEqual(rows[d.FILES[5]]['state'],'read');self.assertEqual(path.read_bytes(),b'synthetic\n');self.assertEqual(ledger.read_bytes(),b'backup\n')

class FakeSocket:
    def __init__(self,data):self.data=bytearray(data);self.sent=[];self.timeouts=[]
    def __enter__(self):return self
    def __exit__(self,*args):return False
    def settimeout(self,t):self.timeouts.append(t)
    def sendall(self,b):self.sent.append(b)
    def recv(self,n):out=self.data[:n];del self.data[:n];return bytes(out)

class TransportTests(unittest.TestCase):
    @patch.dict(os.environ,{},clear=True)
    def test_transport(self):
        s=FakeSocket(b'OKAYOKAY'+wire())
        with patch.object(d.socket,'create_connection',return_value=s) as conn:
            self.assertEqual(d.snapshot('emulator-5554')['zone'],'America/New_York')
        conn.assert_called_once_with(('127.0.0.1',5037),timeout=1.5)
        self.assertTrue(s.sent[0].endswith(b'host:transport:emulator-5554'));self.assertIn(b'shell:',s.sent[1]);self.assertEqual(len(s.sent),2)
    @patch.dict(os.environ,{},clear=True)
    def test_overflow(self):
        with patch.object(d.socket,'create_connection',return_value=FakeSocket(b'OKAYOKAY'+b'x'*(d.WIRE_LIMIT+1))):self.assertEqual(d.snapshot('emulator-5554')['unavailable'],'wire limit')
    @patch.dict(os.environ,{},clear=True)
    def test_rejection(self):
        with patch.object(d.socket,'create_connection',return_value=FakeSocket(b'FAIL')):self.assertEqual(d.snapshot('emulator-5554')['unavailable'],'OSError')
    @patch.dict(os.environ,{},clear=True)
    def test_timeout(self):
        with patch.object(d.socket,'create_connection',side_effect=TimeoutError):self.assertEqual(d.snapshot('emulator-5554')['unavailable'],'TimeoutError')
    def test_other_server(self):
        with patch.dict(os.environ,{'ADB_SERVER_SOCKET':'tcp:remote:5037'}),patch.object(d.socket,'create_connection') as c:
            self.assertEqual(d.snapshot('emulator-5554')['unavailable'],'non-default ADB server');c.assert_not_called()
    def test_invalid_serial(self):
        with patch.object(d.socket,'create_connection') as c:self.assertEqual(d.snapshot('physical')['unavailable'],'invalid serial');c.assert_not_called()

class CheckpointTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.addCleanup(self.tmp.cleanup);self.root=Path(self.tmp.name);self.ui=self.root/'ui.xml';self.ui.write_text('<hierarchy/>');self.obs=d.DstObservation('emulator-5554',29,'gap',ID,'2027-03-17T12:00','2027-03-14T02:30','2027-03-16T12:00',self.root,self.ui)
    def records(self):return [json.loads(x) for x in (self.root/'dst-gap-checkpoints.jsonl').read_text().splitlines()]
    @patch.object(d,'snapshot',return_value={'unavailable':'test'})
    def test_six_checkpoints(self,m):
        for phase in d.PHASES:self.obs.checkpoint(phase)
        self.assertEqual([r['phase'] for r in self.records()],list(d.PHASES));self.assertEqual(m.call_count,6);self.assertEqual(self.records()[3]['last_ui']['source'],'existing dump; may be stale')
    @patch.object(d,'snapshot',return_value={})
    def test_duplicate(self,m):
        self.obs.checkpoint('before-save');self.obs.checkpoint('before-save');self.assertEqual(m.call_count,1)
    @patch.object(d,'snapshot',return_value={})
    def test_budget(self,m):
        self.obs.elapsed=d.CASE_BUDGET;self.obs.checkpoint('before-save');m.assert_not_called();self.assertEqual(self.records()[0]['data']['unavailable'],'case time budget')
    @patch.object(d,'snapshot',return_value={})
    def test_exception_identity(self,m):
        exc=AssertionError('original');caught=None
        try:
            with self.obs.warning_result():raise exc
        except AssertionError as e:caught=e
        self.assertIs(caught,exc);self.assertEqual(self.records()[0]['outcome'],'AssertionError')
    @patch.object(d,'snapshot',return_value={})
    def test_success(self,m):
        with self.obs.warning_result():value=42
        self.assertEqual(value,42);self.assertEqual(self.records()[0]['outcome'],'returned')
    @patch.object(d,'snapshot',side_effect=OSError)
    def test_diagnostic_failure(self,m):
        with self.obs.warning_result():value=42
        self.assertEqual(value,42)
    @patch.object(d,'snapshot',return_value={})
    def test_size_cap(self,m):
        with patch.object(d,'CASE_LIMIT',1):self.obs.checkpoint('before-save')
        self.assertEqual((self.root/'dst-gap-checkpoints.jsonl').stat().st_size,0)
    @patch.object(d,'snapshot',return_value={})
    def test_ui_cap(self,m):
        self.ui.write_bytes(b'x'*(d.UI_LIMIT+1));self.obs.checkpoint('before-save');self.assertEqual(self.records()[0]['last_ui']['unavailable'],'size')
    @patch.object(d,'snapshot',return_value={})
    def test_disk_error_preserves_assertion(self,m):
        self.obs.directory=self.ui
        with self.assertRaisesRegex(AssertionError,'original'):
            with self.obs.warning_result():raise AssertionError('original')

if __name__=='__main__':unittest.main(verbosity=2)
