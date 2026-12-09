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

# Explicitly simulated SDK output, using the renumbering pattern observed in CI.
PROVIDER_XML = '<paths><files-path name="fixture" path="exports/"/></paths>'
COMMON_DUMP = ('Package name=org.relay.home id=7f\n'
               '  type drawable id=04 entryCount=1\n'
               '    resource 0x7f040013 drawable/relay_icon\n'
               '      () (file) res/drawable/relay_icon.xml type=XML\n'
               '  type style id=0a entryCount=1\n'
               '    resource 0x7f0a0000 style/RelayTheme\n'
               '      () (style)\n'
               '  type xml id=0c entryCount=3\n')
def mock_dump(after):
    names = ('ordinary_backup_rules','ordinary_data_extraction_rules','relay_file_paths') if after else ('relay_file_paths',)
    return COMMON_DUMP + ''.join(f'    resource 0x7f0c{i:04x} xml/{n}\n      () (file) res/xml/{n}.xml type=XML\n' for i,n in enumerate(names))
def mock_manifest(value,after):
    mapping={'@drawable/relay_icon':'0x7f040013','@style/RelayTheme':'0x7f0a0000',
             '@xml/relay_file_paths':'0x7f0c0002' if after else '0x7f0c0000',
             '@xml/ordinary_backup_rules':'0x7f0c0000','@xml/ordinary_data_extraction_rules':'0x7f0c0001'}
    for name, ident in mapping.items():
        value=value.replace(name,'@ref/'+ident)
    return value.replace('<manifest ','<manifest package="org.relay.home" ',1)

class MockSdkVerifierTests(unittest.TestCase):
    def exercise(self, *, after_manifest=AFTER, rules=None, entries=None, command_error=False, expected=None, after_dump=None, after_provider=PROVIDER_XML, compiled_override=None):
        rules = XML if rules is None else rules
        entries = [('res/xml/'+n, b'\x03\x00mock') for n in NAMES] if entries is None else entries
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            before, after, out = root/'before.apk', root/'after.apk', root/'report'
            with zipfile.ZipFile(before, 'w') as z:
                z.writestr('res/xml/relay_file_paths.xml', b'\x03\x00mock')
            with warnings.catch_warnings():
                warnings.simplefilter('ignore', UserWarning)
                with zipfile.ZipFile(after, 'w') as z:
                    z.writestr('res/xml/relay_file_paths.xml', b'\x03\x00mock')
                    for name,data in entries:
                        z.writestr(name,data)
            def fake_run(args, **kwargs):
                if command_error:
                    raise subprocess.CalledProcessError(1,args)
                if args[1:3] == ['manifest','print']:
                    candidate=Path(args[3]) == after
                    value=mock_manifest(after_manifest if candidate else BEFORE,candidate)
                    if candidate and compiled_override is not None:
                        value=compiled_override(value)
                elif args[1:3] == ['dump','resources']:
                    candidate=Path(args[3]) == after
                    value=after_dump if candidate and after_dump is not None else mock_dump(candidate)
                elif args[1:4] == ['resources','xml','--file']:
                    name=Path(args[4]).name
                    value=(after_provider if Path(args[5])==after else PROVIDER_XML) if name=='relay_file_paths.xml' else rules[name]
                else:
                    raise AssertionError(f'unexpected mock invocation: {args}')
                return subprocess.CompletedProcess(args,0,stdout=value)
            with patch('verify_rules.subprocess.run',side_effect=fake_run), contextlib.redirect_stdout(io.StringIO()):
                if expected:
                    with self.assertRaises(expected):
                        apk_pair(Path('/mock/apkanalyzer'),Path('/mock/aapt2'),before,after,out)
                    self.assertFalse((out/'result.json').exists(), 'invalid input produced success evidence')
                else:
                    apk_pair(Path('/mock/apkanalyzer'),Path('/mock/aapt2'),before,after,out)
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

    def test_reject_wrong_numeric_reference(self):
        self.exercise(compiled_override=lambda x:x.replace('fullBackupContent="@ref/0x7f0c0000"','fullBackupContent="@ref/0x7f0c0001"'),expected=ValueError)
    def test_reject_unresolved_numeric_reference(self):
        self.exercise(compiled_override=lambda x:x.replace('0x7f0c0001','0x7f0c9999'),expected=ValueError)
    def test_reject_wrong_provider(self):
        self.exercise(compiled_override=lambda x:x.replace('resource="@ref/0x7f0c0002"','resource="@ref/0x7f0c0000"'),expected=ValueError)
    def test_reject_provider_content_change(self):
        self.exercise(after_provider=PROVIDER_XML.replace('exports/','other/'),expected=ValueError)
    def test_reject_duplicate_resource_id(self):
        self.exercise(after_dump=mock_dump(True).replace('resource 0x7f0c0001','resource 0x7f0c0000'),expected=ValueError)
    def test_reject_wrong_resource_path(self):
        self.exercise(after_dump=mock_dump(True).replace('res/xml/ordinary_backup_rules.xml','res/xml/relay_file_paths.xml'),expected=ValueError)
    def test_reject_alias(self):
        self.exercise(after_dump=mock_dump(True).replace('(file) res/xml/ordinary_backup_rules.xml type=XML','(reference) @xml/relay_file_paths'),expected=ValueError)
    def test_reject_qualified_mapping(self):
        self.exercise(after_dump=mock_dump(True).replace('() (file) res/xml/ordinary_backup_rules.xml type=XML','(v31) (file) res/xml-v31/ordinary_backup_rules.xml type=XML'),expected=ValueError)
    def test_reject_second_configuration(self):
        self.exercise(after_dump=mock_dump(True).replace('() (file) res/xml/ordinary_backup_rules.xml type=XML','() (file) res/xml/ordinary_backup_rules.xml type=XML\n      (v31) (file) res/xml-v31/ordinary_backup_rules.xml type=XML'),expected=ValueError)
    def test_reject_wrong_package(self):
        self.exercise(after_dump=mock_dump(True).replace('name=org.relay.home','name=org.example.other'),expected=ValueError)

if __name__=='__main__':
    unittest.main(verbosity=2)
