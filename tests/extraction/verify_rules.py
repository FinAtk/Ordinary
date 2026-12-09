"""Fail-closed structural checks for source or SDK-decoded XML; no device writes."""
from pathlib import Path
import xml.etree.ElementTree as ET
import argparse
import hashlib
import subprocess
import json
import zipfile

NS = '{http://schemas.android.com/apk/res/android}'
DOMAINS = {'root','file','database','sharedpref','external','device_root','device_file','device_database','device_sharedpref'}
ROOT_DOT_DOMAINS = {'database','sharedpref','device_database','device_sharedpref'}
REFS = {NS+'fullBackupContent':'@xml/ordinary_backup_rules', NS+'dataExtractionRules':'@xml/ordinary_data_extraction_rules'}
BASE = '8390b495d9c837c560ee222a190c838e1344a1b3'
MANIFEST = 'app/src/main/AndroidManifest.xml'
NAMES = ('ordinary_backup_rules.xml','ordinary_data_extraction_rules.xml')

def require(condition, message):
    if not condition:
        raise ValueError(message)

def parse(value):
    require('<!DOCTYPE' not in value.upper() and '<!ENTITY' not in value.upper(), 'unexpected XML declaration')
    return ET.fromstring(value)

def validate_section(section):
    require(not section.attrib and not (section.text or '').strip(), f'{section.tag}: attributes or text')
    rows = list(section)
    require(len(rows) == len(DOMAINS), f'{section.tag}: incorrect number of exclusions')
    seen = set()
    for row in rows:
        require(row.tag == 'exclude' and not list(row) and not (row.text or '').strip() and not (row.tail or '').strip(), 'unexpected rule content')
        require(set(row.attrib) == {'domain','path'}, 'wrong exclusion attributes')
        domain = row.get('domain')
        require(domain in DOMAINS and domain not in seen, 'unknown or repeated domain')
        required_path = '.' if domain in ROOT_DOT_DOMAINS else './'
        require(row.get('path') == required_path, 'wrong exclusion path for '+domain)
        seen.add(domain)
    require(seen == DOMAINS, 'missing domain')

def validate_rules(legacy, modern):
    legacy, modern = parse(legacy), parse(modern)
    require(legacy.tag == 'full-backup-content', 'incorrect legacy root')
    validate_section(legacy)
    require(modern.tag == 'data-extraction-rules' and not modern.attrib and not (modern.text or '').strip(), 'incorrect modern root')
    require([r.tag for r in modern] == ['cloud-backup','device-transfer'], 'both modern sections required exactly once')
    for section in modern:
        require(not (section.tail or '').strip(), 'unexpected section tail')
        validate_section(section)

def canonical(e):
    return (e.tag, tuple(sorted(e.attrib.items())), (e.text or '').strip(), (e.tail or '').strip(), tuple(canonical(c) for c in e))

def validate_manifest(before, after):
    before, after = parse(before), parse(after)
    require(before.tag == after.tag == 'manifest', 'wrong manifest root')
    require(len(before.findall('application')) == len(after.findall('application')) == 1, 'application count')
    old, new = before.find('application'), after.find('application')
    for app in (old, new):
        require(app.get(NS+'allowBackup') == 'false' and NS+'backupAgent' not in app.attrib, 'backup opt-out/agent mismatch')
    for attr, value in REFS.items():
        require(attr not in old.attrib and new.get(attr) == value, f'missing, unresolved or overridden {attr}')
        del new.attrib[attr]
    require(canonical(before) == canonical(after), 'manifest differs outside two approved additions')

def baseline(root):
    blob = subprocess.check_output(['git','-C',str(root),'rev-parse',BASE+':'+MANIFEST],text=True).strip()
    require(blob=='01965355c941b1f3774798b759f55a1dba0b117c', 'baseline manifest mismatch')
    return subprocess.check_output(['git','-C',str(root),'show',BASE+':'+MANIFEST],text=True)

def source(root):
    main = root/'app/src/main'
    validate_manifest(baseline(root), (main/'AndroidManifest.xml').read_text())
    validate_rules(*((main/'res/xml'/n).read_text() for n in NAMES))
    print('PASS SOURCE: exact baseline manifest and all 27 exclusions; NOT APK or transport evidence')

def apk_pair(tool, before, after, out):
    """Compare matching build variants. Fail rather than guess unresolved resource refs."""
    out.mkdir(parents=True, exist_ok=False)
    def run(*args):
        return subprocess.run([str(tool),*map(str,args)],check=True,capture_output=True,text=True,timeout=120).stdout
    def inspect(apk, name):
        result=run('manifest','print',apk)
        (out/f'{name}-manifest.xml').write_text(result)
        return result
    b, a = inspect(before,'before'), inspect(after,'after')
    validate_manifest(b,a)
    rules=[]
    with zipfile.ZipFile(after) as z:
        names=z.namelist()
        for name in NAMES:
            path='res/xml/'+name
            require(names.count(path)==1,'missing/duplicate compiled resource: '+path)
            require([n for n in names if n.startswith('res/xml') and n.endswith('/'+name)]==[path], 'alternate compiled resource variant: '+name)
            require(z.read(path)[:2]==b'\x03\x00','resource is not Android binary XML: '+path)
            value=run('resources','xml','--file','/'+path,after)
            (out/name).write_text(value)
            rules.append(value)
    validate_rules(*rules)
    report={'status':'PASS_COMPILED_XML_ONLY','before_sha256':hashlib.sha256(before.read_bytes()).hexdigest(),'after_sha256':hashlib.sha256(after.read_bytes()).hexdigest(),'limits':'No runtime parser, transport, upgrade or physical evidence.'}
    (out/'result.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps(report))

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--source',type=Path)
    p.add_argument('--apkanalyzer',type=Path)
    p.add_argument('--before',type=Path)
    p.add_argument('--after',type=Path)
    p.add_argument('--out',type=Path)
    args=p.parse_args()
    if args.source is not None and not any([args.apkanalyzer,args.before,args.after,args.out]):
        source(args.source)
    elif args.source is None and all([args.apkanalyzer,args.before,args.after,args.out]):
        apk_pair(args.apkanalyzer,args.before,args.after,args.out)
    else:
        p.error('choose --source or all four APK-pair arguments')
if __name__=='__main__':
    main()
