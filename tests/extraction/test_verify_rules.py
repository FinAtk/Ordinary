"""Source mutations and mock SDK output only; no Android device evidence."""
import contextlib
import io
import json
from pathlib import Path
import re
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import warnings
import zipfile
from verify_rules import validate_manifest, validate_rules, source, baseline, apk_pair, NAMES
ROOT = Path(__file__).resolve().parents[2]
BEFORE = baseline(ROOT)
AFTER = (ROOT/'app/src/main/AndroidManifest.xml').read_text()
XML = {n: (ROOT/'app/src/main/res/xml'/n).read_text() for n in NAMES}
LEGACY, MODERN = (XML[n] for n in NAMES)

class RulesTests(unittest.TestCase):
    def test_baseline(self):
        source(ROOT)
    def test_manifest_failures(self):
        cases = {
            'allow backup': AFTER.replace('allowBackup="false"','allowBackup="true"'),
            'missing modern': AFTER.replace(' android:dataExtractionRules="@xml/ordinary_data_extraction_rules"',''),
            'wrong ref': AFTER.replace('@xml/ordinary_backup_rules','@xml/other'),
            'agent': AFTER.replace('<application ','<application android:backupAgent=".Agent" '),
            'permission': AFTER.replace('android.permission.ACCESS_NETWORK_STATE','android.permission.INTERNET'),
            'exported': AFTER.replace('android:exported="false"','android:exported="true"',1),
            'label': AFTER.replace('android:label="Ordinary"','android:label="Other"'),
            'duplicate app': AFTER.replace('</manifest>','<application/></manifest>'),
        }
        for name, value in cases.items():
            with self.subTest(name=name), self.assertRaises(ValueError):
                validate_manifest(BEFORE,value)
    def test_legacy_failures(self):
        cases = {
            'missing domain': re.sub(r'<exclude domain="root" path="\./"\s*/>','',LEGACY),
            'duplicate domain': LEGACY.replace('domain="root"','domain="file"'),
            'unknown': LEGACY.replace('domain="root"','domain="cache"'),
            'wildcard': LEGACY.replace('path="./"','path="*"',1),
            'traversal': LEGACY.replace('path="./"','path="../"',1),
            'include': LEGACY.replace('<exclude ','<include ',1),
            'extra attr': LEGACY.replace('path="./"','path="./" requireFlags="clientSideEncryption"',1),
            'extra rule': LEGACY.replace('</full-backup-content>','<exclude domain="file" path="./"/></full-backup-content>'),
        }
        for name,value in cases.items():
            with self.subTest(name=name), self.assertRaises(ValueError):
                validate_rules(value,MODERN)
    def test_domain_root_paths(self):
        # Reject the exact pre-correction slash spelling and narrower paths.
        for domain in ('database','sharedpref','device_database','device_sharedpref'):
            for bad in ('./','specific-file','../',''):
                before = f'domain="{domain}" path="."'
                after = f'domain="{domain}" path="{bad}"'
                for label, legacy, modern in (
                    ('legacy', LEGACY.replace(before,after,1), MODERN),
                    ('cloud', LEGACY, MODERN.replace(before,after,1)),
                    ('transfer', LEGACY, MODERN[::-1].replace(before[::-1],after[::-1],1)[::-1]),
                ):
                    with self.subTest(domain=domain, path=bad, section=label), self.assertRaises(ValueError):
                        validate_rules(legacy,modern)
    def test_modern_failures(self):
        cases = {
            'missing transfer': re.sub(r'<device-transfer>.*?</device-transfer>','',MODERN,flags=re.S),
            'empty cloud': re.sub(r'<cloud-backup>.*?</cloud-backup>','<cloud-backup/>',MODERN,flags=re.S),
            'empty transfer': re.sub(r'<device-transfer>.*?</device-transfer>','<device-transfer/>',MODERN,flags=re.S),
            'duplicate section': MODERN.replace('device-transfer','cloud-backup'),
            'encryption flag': MODERN.replace('<cloud-backup>','<cloud-backup disableIfNoEncryptionCapabilities="true">'),
            'new section': MODERN.replace('</data-extraction-rules>','<cross-platform-transfer/></data-extraction-rules>'),
            'unexpected text': MODERN.replace('<cloud-backup>','<cloud-backup>unexpected'),
        }
        for name,value in cases.items():
            with self.subTest(name=name), self.assertRaises(ValueError):
                validate_rules(LEGACY,value)

class MockSdkVerifierTests(unittest.TestCase):
    def exercise(self, *, after_manifest=AFTER, rules=None, entries=None, command_error=False, expected=None):
        rules = XML if rules is None else rules
        entries = [('res/xml/'+n, b'\x03\x00mock') for n in NAMES] if entries is None else entries
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            before, after, out = root/'before.apk', root/'after.apk', root/'report'
            with zipfile.ZipFile(before, 'w') as z:
                z.writestr('mock.txt', 'baseline fixture')
            with warnings.catch_warnings():
                warnings.simplefilter('ignore', UserWarning)
                with zipfile.ZipFile(after, 'w') as z:
                    for name,data in entries:
                        z.writestr(name,data)
            def fake_run(args, **kwargs):
                if command_error:
                    raise subprocess.CalledProcessError(1,args)
                if args[1:3] == ['manifest','print']:
                    value = BEFORE if Path(args[3]) == before else after_manifest
                elif args[1:4] == ['resources','xml','--file']:
                    value = rules[Path(args[4]).name]
                else:
                    raise AssertionError(f'unexpected mock invocation: {args}')
                return subprocess.CompletedProcess(args,0,stdout=value)
            with patch('verify_rules.subprocess.run',side_effect=fake_run), contextlib.redirect_stdout(io.StringIO()):
                if expected:
                    with self.assertRaises(expected):
                        apk_pair(Path('/mock/apkanalyzer'),before,after,out)
                    self.assertFalse((out/'result.json').exists(), 'invalid input produced success evidence')
                else:
                    apk_pair(Path('/mock/apkanalyzer'),before,after,out)
                    result=json.loads((out/'result.json').read_text())
                    self.assertEqual(result['status'],'PASS_COMPILED_XML_ONLY')
                    self.assertIn('No runtime parser',result['limits'])
                    self.assertNotEqual(result['before_sha256'],result['after_sha256'])
    def test_valid_mock_decoder(self):
        self.exercise()
    def test_reject_missing_binary_resource(self):
        self.exercise(entries=[('res/xml/'+NAMES[0],b'\x03\x00mock')],expected=ValueError)
    def test_reject_duplicate_resource(self):
        self.exercise(entries=[('res/xml/'+n,b'\x03\x00mock') for n in (*NAMES,NAMES[0])],expected=ValueError)
    def test_reject_qualified_alternative(self):
        self.exercise(entries=[('res/xml/'+n,b'\x03\x00mock') for n in NAMES]+[('res/xml-v31/'+NAMES[0],b'\x03\x00mock')],expected=ValueError)
    def test_reject_plaintext_resource(self):
        self.exercise(entries=[('res/xml/'+n,XML[n].encode()) for n in NAMES],expected=ValueError)
    def test_reject_wrong_decoded_manifest(self):
        self.exercise(after_manifest=AFTER.replace('allowBackup="false"','allowBackup="true"'),expected=ValueError)
    def test_reject_wrong_decoded_rules(self):
        self.exercise(rules={**XML,NAMES[1]:'<data-extraction-rules/>'},expected=ValueError)
    def test_reject_decoder_failure(self):
        self.exercise(command_error=True,expected=subprocess.CalledProcessError)

if __name__=='__main__':
    unittest.main(verbosity=2)
