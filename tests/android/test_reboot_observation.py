"""Offline tests; no Android emulator, GitHub, or actual ADB server needed."""
import ast
import contextlib
import io
import json
import os
import socket
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import unittest
from unittest.mock import Mock, patch
import reboot_observation as obs

BOOT_A = '00000000-0000-4000-8000-000000000001'
BOOT_B = '00000000-0000-4000-8000-000000000002'

class FakeSocket:
    def __init__(self, data):
        self.data = bytearray(data)
        self.sent = []
    def __enter__(self): return self
    def __exit__(self, *args): pass
    def settimeout(self, value):
        if value <= 0: raise AssertionError('nonpositive timeout')
    def sendall(self, value): self.sent.append(value)
    def recv(self, n):
        n = min(3, n, len(self.data))  # fragmented network reads
        result = bytes(self.data[:n]); del self.data[:n]
        return result

class ObservationTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.path = Path(self.tmp.name)
        self.o = obs.RebootObservation('emulator-5554', 29, self.path)
    def records(self, file='reboot-events.jsonl'):
        return [json.loads(l) for l in (self.path/file).read_text().splitlines()]
    def test_success_exact_once(self):
        operation = Mock(return_value=object()); value = operation.return_value
        with self.o.phase('idle-unforce'):
            result = operation('dumpsys', 'deviceidle', 'unforce', timeout=60)
        self.assertIs(result, value)
        operation.assert_called_once_with('dumpsys', 'deviceidle', 'unforce', timeout=60)
        self.assertEqual([r['status'] for r in self.records()], ['start', 'returned'])
        self.assertGreaterEqual(self.records()[1]['elapsed_seconds'], 0)
    def test_original_errors_identity(self):
        for exc in [subprocess.TimeoutExpired(['adb','reboot'],60), subprocess.CalledProcessError(1,['adb']), AssertionError('secret fixture'), ValueError('fixture')]:
            with self.subTest(error=type(exc).__name__), patch.object(obs, 'isolated_snapshot', return_value={}):
                op = Mock(side_effect=exc)
                try:
                    with self.o.phase('receiver-restoration'): op()
                except Exception as actual:
                    self.assertIs(actual, exc)
                else: self.fail('operation failure swallowed')
                op.assert_called_once()
        self.assertNotIn('secret fixture', (self.path/'reboot-failure.jsonl').read_text())
        self.assertEqual(sum(r['status']=='failed' for r in self.records('reboot-failure.jsonl')), 4)
    def test_observer_errors_do_not_hide_success(self):
        with patch.object(self.o, '_record', side_effect=OSError()), contextlib.redirect_stderr(io.StringIO()):
            with self.o.phase('read-token'): result=42
        self.assertEqual(result,42)
    def test_observer_errors_do_not_hide_failure(self):
        err = AssertionError('original')
        with patch.object(self.o, '_record', side_effect=OSError()), patch.object(self.o,'_failure',side_effect=ValueError()), contextlib.redirect_stderr(io.StringIO()):
            try:
                with self.o.phase('read-token'): raise err
            except AssertionError as e: self.assertIs(e,err)
            else: self.fail('missing original exception')
    def test_control_flow_not_swallowed(self):
        err=KeyboardInterrupt()
        try:
            with self.o.phase('read-token'): raise err
        except KeyboardInterrupt as e: self.assertIs(e,err)
        else: self.fail('cancel swallowed')
    def test_file_failure_nonfatal(self):
        self.o.directory = self.path/'not-directory'; self.o.directory.write_text('file')
        with contextlib.redirect_stderr(io.StringIO()):
            with self.o.phase('read-token'): value=123
        self.assertEqual(value,123)
    def test_failure_file_reserved(self):
        (self.path/'reboot-events.jsonl').write_bytes(b'x'*obs.EVENT_LIMIT)
        with patch.object(obs,'isolated_snapshot',return_value={}),contextlib.redirect_stderr(io.StringIO()),self.assertRaises(AssertionError):
            with self.o.phase('alarm-and-ledger'): raise AssertionError()
        self.assertEqual((self.path/'reboot-events.jsonl').stat().st_size,obs.EVENT_LIMIT)
        self.assertEqual(self.records('reboot-failure.jsonl')[0]['status'],'failed')
    def test_file_cap(self):
        p=self.path/'limited'
        for _ in range(100): obs.append_record(p,1024,{'phase':'x','host':{'data':'x'*100}})
        self.assertLessEqual(p.stat().st_size,1024)
        self.assertEqual(obs.EVENT_LIMIT+obs.SAMPLE_LIMIT+obs.FAILURE_LIMIT,obs.LIMIT)
    def test_oversize_host_record_reduced(self):
        p=self.path/'large'
        self.assertTrue(obs.append_record(p,obs.EVENT_LIMIT,{'phase':'x','host':{'data':'x'*20000}}))
        self.assertEqual(json.loads(p.read_text())['host']['unavailable'],'record limit')
    def test_process_missing_data(self):
        self.assertIsNone(obs.process_snapshot(self.path/'missing')['processes'])
        self.assertIsNone(obs.tcp_snapshot('emulator-5554',self.path)['tcp'])
        self.assertIn('unavailable',obs.cgroup_snapshot(self.path))
    def test_process_filters_and_fields(self):
        for pid,comm in [('11','adb'),('12','qemu-system-x86'),('13','unrelated')]:
            p=self.path/pid; p.mkdir(); (p/'comm').write_text(comm+'\n'); (p/'stat').write_text(pid+' ('+comm+') S '+' '.join(str(i) for i in range(1,23))); (p/'wchan').write_text('wait\n')
        rows=obs.process_snapshot(self.path)['processes']
        self.assertEqual([r['pid'] for r in rows],[11,12]);self.assertEqual(rows[0]['start_ticks'],19)
        self.assertEqual(rows[0]['state'],'S');self.assertEqual(rows[0]['wchan'],'wait')
    def test_tcp_only_selected_ports(self):
        p=self.path/'net';p.mkdir();(p/'tcp').write_text('header\n0: 0100007F:13AD 00000000:0000 0A\n1: 0100007F:15B2 0100007F:15B3 01\n2: 0100007F:1111 0100007F:2222 01\n')
        data=obs.tcp_snapshot('emulator-5554',self.path)['tcp']['counts']
        self.assertEqual(data,{'local:5037:0A':1,'local:5554:01':1,'remote:5555:01':1})
    def test_cgroup_v2_mount_root(self):
        p=self.path/'self';p.mkdir();cg=self.path/'mount';(cg/'child').mkdir(parents=True)
        (p/'cgroup').write_text('0::/runner/child\n');(p/'mountinfo').write_text(f'1 0 0:1 /runner {cg} rw - cgroup2 cgroup rw\n');(cg/'child'/'cpu.max').write_text('400000 100000\n')
        self.assertEqual(obs.cgroup_snapshot(self.path)['v2']['cpu.max'],'400000 100000\n')
        self.assertIsNone(obs.cgroup_snapshot(self.path)['v2']['memory.max'])
    def test_cgroup_v1(self):
        p=self.path/'self';p.mkdir();cg=self.path/'memory';(cg/'run').mkdir(parents=True)
        (p/'cgroup').write_text('4:memory:/run\n');(p/'mountinfo').write_text(f'1 0 0:1 / {cg} rw - cgroup cgroup rw,memory\n');(cg/'run'/'memory.failcnt').write_text('7\n')
        self.assertEqual(obs.cgroup_snapshot(self.path)['memory']['memory.failcnt'],'7\n')
    def test_snapshot_timeout_bounded(self):
        with patch.object(subprocess,'run',side_effect=subprocess.TimeoutExpired(['fake'],1)) as run:
            self.assertEqual(obs.isolated_snapshot('emulator-5554'),{'unavailable':'TimeoutExpired'})
        self.assertEqual(run.call_args.kwargs['timeout'],obs.PROBE_TIMEOUT)
        self.assertNotIn('adb',run.call_args.args[0])
    def test_snapshot_output_limit(self):
        with patch.object(subprocess,'run',return_value=Mock(stdout=b'x'*(obs.RECORD_LIMIT+1))):
            self.assertEqual(obs.isolated_snapshot('emulator-5554'),{'unavailable':'snapshot size'})
    def test_snapshot_real_host_only(self):
        snap=obs.isolated_snapshot('emulator-5554')
        self.assertIn('processes',snap);self.assertIn('tcp',snap)
    def test_no_sampler_except_reboot(self):
        with patch.object(subprocess,'Popen') as popen:
            with self.o.phase('idle-unforce'): pass
            with self.o.phase('boot-completed'): pass
        popen.assert_not_called()
    def test_sampler_success_reaped(self):
        with patch.object(obs,'isolated_snapshot',return_value={}),patch.object(subprocess,'Popen') as p:
            proc=p.return_value;proc.poll.return_value=None;proc.wait.return_value=-15
            with self.o.phase('reboot'): pass
        proc.terminate.assert_called_once();proc.wait.assert_called_once_with(timeout=0.3);self.assertIsNone(self.o.sampler)
        self.assertEqual(p.call_args.args[0][2],'--sample');self.assertNotIn('adb',p.call_args.args[0])
    def test_sampler_kill_fallback_preserves_failure(self):
        err=subprocess.TimeoutExpired(['adb','reboot'],60)
        with patch.object(obs,'isolated_snapshot',return_value={}),patch.object(subprocess,'Popen') as p:
            proc=p.return_value;proc.poll.return_value=None;proc.wait.side_effect=[subprocess.TimeoutExpired(['sampler'],.3),-9]
            try:
                with self.o.phase('reboot'): raise err
            except subprocess.TimeoutExpired as actual:self.assertIs(actual,err)
            else:self.fail('original error not raised')
        proc.kill.assert_called_once();self.assertIsNone(self.o.sampler)
        self.assertEqual(self.records('reboot-failure.jsonl')[0]['phase'],'reboot')
    def test_sampler_spawn_failure_nonfatal(self):
        with patch.object(obs,'isolated_snapshot',return_value={}),patch.object(subprocess,'Popen',side_effect=OSError()),contextlib.redirect_stderr(io.StringIO()):
            with self.o.phase('reboot'): value=1
        self.assertEqual(value,1)
    def test_sampler_real_lifecycle(self):
        started=time.monotonic()
        with self.o.phase('reboot'):
            p=self.o.sampler
            self.assertIsNotNone(p)
            deadline=time.monotonic()+9
            sample=self.path/'reboot-host-samples.jsonl'
            while time.monotonic()<deadline:
                if sample.exists() and sample.read_bytes().endswith(b'\n'): break
                time.sleep(.05)
        self.assertIsNotNone(p.poll());self.assertIsNone(self.o.sampler)
        self.assertLess(time.monotonic()-started,14)
        self.assertLess(self.o.overhead,10)
        samples=self.records('reboot-host-samples.jsonl');self.assertGreaterEqual(len(samples),1)
        self.assertEqual(samples[0]['serial'],'emulator-5554');self.assertEqual(samples[0]['api'],29)
    def test_guest_protocol_fragmented_response(self):
        fake=FakeSocket(b'OKAYOKAY'+f'{BOOT_B}\n12.30 45.60\n'.encode())
        with patch.dict(os.environ,{'ADB_SERVER_SOCKET':'','ANDROID_ADB_SERVER_PORT':'5037','ANDROID_ADB_SERVER_ADDRESS':''}),patch.object(socket,'create_connection',return_value=fake) as connect,patch.object(subprocess,'Popen') as spawn:
            result=obs.boot_identity('emulator-5554')
        self.assertEqual(result,{'boot_id':BOOT_B,'uptime_seconds':12.30});connect.assert_called_once_with(('127.0.0.1',5037),timeout=1.5);spawn.assert_not_called()
        self.assertEqual([x[4:].decode() for x in fake.sent],['host:transport:emulator-5554','shell:cat /proc/sys/kernel/random/boot_id; cat /proc/uptime'])
    def test_guest_fail_closed(self):
        for data in [b'FAIL',b'OKAYFAIL',b'OKAYOKAYgarbage\n',b'OKAY']:
            with self.subTest(data=data),patch.dict(os.environ,{'ADB_SERVER_SOCKET':'','ANDROID_ADB_SERVER_PORT':'5037','ANDROID_ADB_SERVER_ADDRESS':''}),patch.object(socket,'create_connection',return_value=FakeSocket(data)):
                self.assertIn('unavailable',obs.boot_identity('emulator-5554'))
    def test_guest_never_contacts_nondefault_or_invalid(self):
        with patch.object(socket,'create_connection') as connect,patch.dict(os.environ,{'ADB_SERVER_SOCKET':'tcp:remote:5037'}):
            self.assertIn('unavailable',obs.boot_identity('emulator-5554'))
            self.assertIn('unavailable',obs.boot_identity('emulator-5554;evil'))
        connect.assert_not_called()
    def test_guest_no_server_does_not_spawn(self):
        with patch.dict(os.environ,{'ADB_SERVER_SOCKET':'','ANDROID_ADB_SERVER_PORT':'5037','ANDROID_ADB_SERVER_ADDRESS':''}),patch.object(socket,'create_connection',side_effect=ConnectionRefusedError()),patch.object(subprocess,'Popen') as spawn:
            self.assertEqual(obs.boot_identity('emulator-5554'),{'unavailable':'ConnectionRefusedError'})
        spawn.assert_not_called()
    def test_boot_comparison(self):
        (self.path/'emulator-ready.txt').write_text('guest_boot_id='+BOOT_A+'\n')
        for actual,expected in [(BOOT_B,'changed'),(BOOT_A,'unchanged-contradiction'),(None,'unavailable')]:
            with patch.object(obs,'boot_identity',return_value={'boot_id':actual}),contextlib.redirect_stdout(io.StringIO()): self.o.postboot()
            self.assertEqual(self.records()[-2]['comparison'],expected)
    def test_missing_ready_identity_explicit(self):
        with patch.object(obs,'boot_identity',return_value={'boot_id':BOOT_B}):self.o.postboot()
        self.assertEqual(self.records()[0]['comparison'],'unavailable')

    def test_guest_deadline_unavailable(self):
        fake=FakeSocket(b'')
        fake.recv=Mock(side_effect=TimeoutError())
        with patch.dict(os.environ,{'ADB_SERVER_SOCKET':'','ANDROID_ADB_SERVER_PORT':'5037','ANDROID_ADB_SERVER_ADDRESS':''}),patch.object(socket,'create_connection',return_value=fake):
            self.assertEqual(obs.boot_identity('emulator-5554'),{'unavailable':'TimeoutError'})
        fake.recv.assert_called_once()

    def _execute_reboot_segment(self, fail=False):
        # Compile and execute the actual modified harness segment with synthetic operations.
        tree=ast.parse(Path(__file__).with_name('reminder-smoke.py').read_text())
        outer=next(n for n in tree.body if isinstance(n,ast.Try) and any(isinstance(x,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='observer' for t in x.targets) for x in n.body))
        start=next(i for i,n in enumerate(outer.body) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='observer' for t in n.targets))
        end=next(i for i,n in enumerate(outer.body) if isinstance(n,ast.Expr) and isinstance(n.value,ast.Call) and isinstance(n.value.func,ast.Attribute) and n.value.func.attr=='postboot')
        segment=compile(ast.Module(body=outer.body[start:end+1],type_ignores=[]),'actual-reboot-segment','exec')
        trace=[]; rebooted=False
        err=subprocess.TimeoutExpired(['adb','reboot'],60)
        def adb(*args,**kw):
            nonlocal rebooted
            trace.append(('adb',args,kw))
            if args==('reboot',):
                if fail: raise err
                rebooted=True
        def shell(*args):
            trace.append(('shell',args))
            return '1' if args==('getprop','sys.boot_completed') else ''
        def state():
            trace.append(('state',));return {'token':2 if rebooted else 1,'ledger.v1':'synthetic'}
        def wait_for(predicate,name,seconds=60):
            trace.append(('wait',name,seconds));self.assertTrue(predicate())
        def scheduler(*args): trace.append(('scheduler',args));return True
        def alarm_present(): trace.append(('alarm',));return True
        def posted(): trace.append(('posted',));return False
        env=dict(RebootObservation=lambda serial,api:self.o,SERIAL='emulator-5554',api=29,adb=adb,shell=shell,state=state,wait_for=wait_for,scheduler=scheduler,alarm_present=alarm_present,posted=posted,recurring=123)
        with patch.object(self.o,'_before_reboot'),patch.object(self.o,'_stop_sampler'),patch.object(obs,'isolated_snapshot',return_value={}),patch.object(self.o,'postboot',side_effect=lambda:trace.append(('postboot',))) as post:
            if fail:
                try: exec(segment,env)
                except subprocess.TimeoutExpired as actual: self.assertIs(actual,err)
                else:self.fail('original reboot error suppressed')
                post.assert_not_called()
            else:
                exec(segment,env);post.assert_called_once()
        return trace

    def test_actual_harness_segment_success_order(self):
        self.assertEqual(self._execute_reboot_segment(),[
            ('state',),('shell',('dumpsys','deviceidle','unforce')),('shell',('dumpsys','battery','reset')),
            ('adb',('reboot',),{}),('adb',('wait-for-device',),{'timeout':180}),('wait','reboot completed',180),
            ('shell',('getprop','sys.boot_completed')),('shell',('input','keyevent','KEYCODE_WAKEUP')),
            ('shell',('wm','dismiss-keyguard')),('wait','boot receiver restored future event',120),
            ('scheduler',('precise',123)),('state',),('wait','alarm registered after reboot',60),('alarm',),('posted',),('state',),('postboot',)])

    def test_actual_harness_segment_failure_order(self):
        self.assertEqual(self._execute_reboot_segment(fail=True),[('state',),('shell',('dumpsys','deviceidle','unforce')),('shell',('dumpsys','battery','reset')),('adb',('reboot',),{})])
        self.assertEqual(self.records('reboot-failure.jsonl')[0]['error_type'],'TimeoutExpired')

    def test_ready_script_exact_legacy_probe_and_new_metadata(self):
        binpath=self.path/'bin';binpath.mkdir();sdk=self.path/'sdk'
        for p in ('emulator','platform-tools','system-images/android-29/default/x86_64'):
            path=sdk/p;path.mkdir(parents=True);(path/'source.properties').write_text('Pkg.Revision=1.2.3\nPkg.Desc=fixture\n')
        log=self.path/'adb-invocations.jsonl';fake=binpath/'adb'
        fake.write_text('#!'+sys.executable+'\n'+"import json,os,sys\nwith open(os.environ['FAKE_ADB_LOG'],'a') as f: f.write(json.dumps(sys.argv[1:])+'\\n')\nif sys.argv[1:]==['version']: print('Android Debug Bridge version fixture')\nelif sys.argv[1:]==['devices']: print('List of devices attached\\nemulator-5554\\tdevice')\nelse: print('sys.boot_completed=1\\nguest_boot_id="+BOOT_A+"\\nguest_uptime_seconds\\n12.34 56.78')\n")
        fake.chmod(0o755)
        env={**os.environ,'PATH':str(binpath)+os.pathsep+os.environ['PATH'],'ANDROID_HOME':str(sdk),'FAKE_ADB_LOG':str(log)}
        subprocess.run(['bash',str(Path(__file__).with_name('observe-reminder-runner.sh')),'ready'],cwd=self.path,env=env,check=True,timeout=12)
        calls=[json.loads(l) for l in log.read_text().splitlines()]
        self.assertEqual(calls[:2],[['version'],['devices']]);self.assertEqual(len(calls),3)
        self.assertEqual(calls[2][:3],['-s','emulator-5554','shell'])
        self.assertIn('cat /proc/sys/kernel/random/boot_id',calls[2][3]);self.assertIn('logcat -b events -d -v brief -s boot_progress_enable_screen:V',calls[2][3])
        data=(self.path/'build/reminder-observation/emulator-ready.txt').read_text();self.assertIn('guest_boot_id='+BOOT_A,data);self.assertIn('package=platform-tools',data);self.assertIn('Pkg.Revision=1.2.3',data)

if __name__=='__main__':unittest.main()
