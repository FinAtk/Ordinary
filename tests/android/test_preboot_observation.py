"""Host-only tests. No ADB server or Android device required."""
import ast
import json
from pathlib import Path
import subprocess
import tempfile
import time
import unittest
from unittest.mock import Mock, patch
import preboot_observation as p


class ObserverTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.obs = p.PrebootObservation('emulator-5554', 29, self.root)
        self.obs.active = True

    def rows(self, name):
        return [json.loads(l) for l in (self.root/name).read_text().splitlines()]

    def test_return_identity_once(self):
        x = object(); f = Mock(return_value=x)
        self.assertIs(self.obs.call(f, ('shell','dumpsys','notification')), x)
        f.assert_called_once_with()
        self.assertEqual(self.obs.rows[0]['operation'], 'notification-query')
        self.assertEqual(self.obs.rows[0]['outcome'], 'returned')

    def test_timeout_identity(self):
        exc = subprocess.TimeoutExpired(['adb','private'],60)
        f = Mock(side_effect=exc)
        with self.assertRaises(subprocess.TimeoutExpired) as caught:
            self.obs.call(f, ('shell','secret'))
        self.assertIs(caught.exception, exc)
        f.assert_called_once_with()
        self.assertEqual(self.obs.rows[0]['outcome'],'timeout')
        self.assertNotIn('secret',str(self.obs.rows));self.assertNotIn('private',str(self.obs.rows))

    def test_called_error(self):
        exc = subprocess.CalledProcessError(1,['adb'],output='secret')
        with self.assertRaises(subprocess.CalledProcessError) as caught:
            self.obs.call(Mock(side_effect=exc),('shell','am','secret'))
        self.assertIs(caught.exception,exc)
        self.assertEqual(self.obs.rows[0]['outcome'],'command-error')
        self.assertNotIn('secret',str(self.obs.rows))

    def test_interrupt_identity(self):
        exc=KeyboardInterrupt()
        with self.assertRaises(KeyboardInterrupt) as caught:
            self.obs.call(Mock(side_effect=exc),('shell',))
        self.assertIs(caught.exception,exc)
        self.assertEqual(self.obs.rows[0]['outcome'],'interrupted')

    def test_fake_clock(self):
        with patch.object(p.time,'monotonic_ns',side_effect=[10,30]):
            self.obs.call(lambda:None,('shell','date','+%s'))
        self.assertEqual(self.obs.rows[0]['elapsed_ns'],20)

    def test_clock_failure_before_call(self):
        f=Mock(return_value=42)
        with patch.object(p.time,'monotonic_ns',side_effect=OSError):
            self.assertEqual(self.obs.call(f,()),42)
        f.assert_called_once_with();self.assertEqual(self.obs.lost,1)

    def test_clock_failure_after_call(self):
        exc=ValueError('original')
        with patch.object(p.time,'monotonic_ns',side_effect=[1,OSError()]):
            with self.assertRaises(ValueError) as caught:self.obs.call(Mock(side_effect=exc),())
        self.assertIs(caught.exception,exc);self.assertEqual(self.obs.lost,1)

    def test_classification_failure(self):
        with patch.object(p,'operation',side_effect=RuntimeError):
            self.assertEqual(self.obs.call(lambda:42,()),42)
        self.assertEqual(self.obs.lost,1)

    def test_inactive(self):
        self.obs.active=False
        self.assertEqual(self.obs.call(lambda:3,()),3);self.assertFalse(self.obs.rows)

    def test_ring_overflow(self):
        for i in range(p.COMMAND_COUNT+9):self.obs.call(lambda:None,())
        self.assertEqual(len(self.obs.rows),p.COMMAND_COUNT);self.assertEqual(self.obs.rows[0]['index'],9)
        self.assertEqual(self.obs.count,p.COMMAND_COUNT+9)

    def test_operation_labels(self):
        cases=[(('shell','dumpsys','deviceidle','unforce'),'idle-unforce'),(('shell','dumpsys','deviceidle'),'idle-query'),(('shell','dumpsys','battery','reset'),'battery-reset'),(('shell','run-as','org.relay.home','cat','shared_prefs/ordinary_reminder_alarm.xml'),'scheduler-state'),(('shell','dumpsys','alarm'),'alarm-query'),(('shell','-T','private'),'fixture-io'),(('shell','run-as','private'),'fixture-io'),(('shell','input','private'),'input'),(('shell','unrecognised','private'),'shell-other')]
        for args,want in cases:self.assertEqual(p.operation(args),want)

    @patch.object(p,'isolated_snapshot',return_value={'unavailable':'test'})
    def test_flush_cap_and_reserved_failure(self,_):
        for i in range(5):self.obs.call(lambda:None,())
        with patch.object(p,'COMMAND_LIMIT',1):self.obs.flush('timeout')
        self.assertEqual((self.root/'preboot-commands.jsonl').stat().st_size,0)
        self.assertEqual(self.rows('preboot-failure.jsonl')[0]['outcome'],'timeout')
        self.assertEqual(self.rows('preboot-summary.jsonl')[-1]['write_omitted'],5)

    @patch.object(p,'isolated_snapshot',return_value={})
    def test_summary_counts(self,_):
        for i in range(p.COMMAND_COUNT+1):self.obs.call(lambda:None,())
        self.obs.flush('returned');s=self.rows('preboot-summary.jsonl')[-1]
        self.assertEqual(s['ring_dropped'],1);self.assertEqual(s['written'],512);self.assertEqual(s['write_omitted'],0)
        self.assertLessEqual((self.root/'preboot-commands.jsonl').stat().st_size,p.COMMAND_LIMIT)

    @patch.object(p,'isolated_snapshot',return_value={})
    @patch.object(p.subprocess,'Popen',side_effect=OSError)
    def test_failed_start(self,_,__):
        with self.obs as o:self.assertEqual(o.call(lambda:7,()),7)
        self.assertEqual(self.rows('preboot-summary.jsonl')[-1]['sampler'],'start-unavailable')
        self.assertFalse(self.obs.active)

    @patch.object(p,'isolated_snapshot',return_value={})
    def test_actual_sampler_reaped(self,_):
        with self.obs:
            child=self.obs.sampler;self.assertIsNotNone(child);self.obs.call(lambda:None,())
        self.assertIsNotNone(child.poll());self.assertEqual(self.obs.sampler_result,'reaped')

    def test_sampler_escalation(self):
        child=Mock();child.poll.return_value=None;child.wait.side_effect=[subprocess.TimeoutExpired('child',0.3),-9];self.obs.sampler=child
        self.obs.stop_sampler();child.terminate.assert_called_once();child.kill.assert_called_once();self.assertEqual(self.obs.sampler_result,'reaped')

    def test_sampler_stop_unverified(self):
        child=Mock();child.poll.return_value=None;child.wait.side_effect=subprocess.TimeoutExpired('child',0.3);self.obs.sampler=child
        self.obs.stop_sampler();self.assertEqual(self.obs.sampler_result,'stop-unverified')

    @patch.object(p,'isolated_snapshot',return_value={})
    def test_scope_original_exception(self,_):
        exc=AssertionError('original')
        with self.assertRaises(AssertionError) as caught:
            with self.obs:raise exc
        self.assertIs(caught.exception,exc);self.assertFalse(self.obs.active)
        self.assertEqual(self.rows('preboot-failure.jsonl')[0]['outcome'],'other-error')

    def test_logging_failure_preserves_exception(self):
        child=Mock();child.poll.return_value=0;child.wait.return_value=0;self.obs.sampler=child
        with patch.object(self.obs,'record',side_effect=OSError):
            self.assertFalse(self.obs.__exit__(ValueError,ValueError('original'),None))
        self.assertEqual(self.obs.sampler_result,'reaped')

    @patch.object(p,'isolated_snapshot',return_value={})
    def test_invalid_serial_no_child(self,_):
        with patch.object(p.subprocess,'Popen') as proc:
            with p.PrebootObservation('physical',29,self.root) as o:self.assertFalse(o.active)
        proc.assert_not_called()

    def test_no_active_adb_commands_in_helper(self):
        tree=ast.parse(Path(p.__file__).read_text())
        self.assertFalse(any(isinstance(n,ast.Constant) and n.value=='adb' for n in ast.walk(tree)))
        self.assertFalse(any(isinstance(n,ast.Import) and any(x.name=='socket' for x in n.names) for n in ast.walk(tree)))

    def test_bounded_host_samples(self):
        with patch.object(p.time,'sleep'),patch.object(p,'host_snapshot',return_value={}),patch.object(p,'append_record',return_value=True) as write:
            p.sample_loop('emulator-5554',29,self.root)
        self.assertEqual(write.call_count,24)
        self.assertEqual([c.args[2]['index'] for c in write.call_args_list],list(range(24)))

    def test_host_snapshot_error(self):
        with patch.object(p.time,'sleep'),patch.object(p,'host_snapshot',side_effect=OSError),patch.object(p,'append_record',return_value=False) as write:
            p.sample_loop('emulator-5554',29,self.root)
        self.assertEqual(write.call_count,1);self.assertEqual(write.call_args.args[2]['host'],{'unavailable':'snapshot error'})

if __name__=='__main__':unittest.main(verbosity=2)
