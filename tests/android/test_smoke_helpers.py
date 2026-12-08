import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch
from smoke_helpers import adb_checked, dump_xml

class SharedHelpersTest(unittest.TestCase):
    @patch("smoke_helpers.subprocess.check_output")
    def test_install_preserves_output_and_timeout(self, cmd):
        cmd.return_value = " data\n"
        self.assertEqual(adb_checked("emulator-5554","shell","cat","x",timeout=35)," data\n")
        cmd.assert_called_once_with(["adb","-s","emulator-5554","shell","cat","x"],text=True,timeout=35)
    @patch("smoke_helpers.subprocess.check_output")
    def test_reminder_preserves_input_stderr_and_strip(self, cmd):
        cmd.return_value = " Success\n"
        self.assertEqual(adb_checked("emulator-5554","shell","-T","x",timeout=60,data="abc",capture_stderr=True,strip=True),"Success")
        cmd.assert_called_once_with(["adb","-s","emulator-5554","shell","-T","x"],text=True,timeout=60,input="abc",stderr=subprocess.STDOUT)
    @patch("smoke_helpers.subprocess.check_output")
    def test_no_retry_on_timeout_or_failure(self, cmd):
        for exc in (subprocess.TimeoutExpired("adb",35),subprocess.CalledProcessError(1,"adb")):
            cmd.reset_mock()
            cmd.side_effect=exc
            with self.assertRaises(type(exc)):
                adb_checked("emulator-5554","shell","x",timeout=35)
            self.assertEqual(cmd.call_count,1)
    def test_dump_exact_evidence(self):
        adb=Mock(side_effect=["dumped","<hierarchy/>\n"])
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)/"last.xml"
            self.assertEqual(dump_xml(adb,"/sdcard/test.xml",p),"<hierarchy/>\n")
            self.assertEqual(p.read_text(),"<hierarchy/>\n")
            self.assertEqual([c.args for c in adb.call_args_list],[("shell","uiautomator","dump","/sdcard/test.xml"),("shell","cat","/sdcard/test.xml")])

if __name__=="__main__":
    unittest.main()
