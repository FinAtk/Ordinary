"""Fail-closed structural checks for source or SDK-decoded XML; no device writes."""
from pathlib import Path
import xml.etree.ElementTree as ET
import argparse
import hashlib
import subprocess
import json
import zipfile
import re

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

# AAPT2 35 resource dumps; resolve IDs separately per APK. No hardcoded IDs.
PACKAGE = 'org.relay.home'
PROVIDER = 'xml/relay_file_paths'
PACKAGE_LINE = re.compile(r'Package name=([A-Za-z0-9_.]+) id=([0-9a-fA-F]{2})')
RESOURCE_LINE = re.compile(r'resource (0x[0-9a-fA-F]{8}) ([A-Za-z0-9_]+/[A-Za-z0-9_.]+)(?:\s.*)?')
REF = re.compile(r'@ref/(0x[0-9a-fA-F]{8})')
FILE = re.compile(r'\((?:default)?\) \(file\) (res/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+\.xml) type=XML(?: src=.+)?')
ANY_FILE = re.compile(r'\([^)]*\) \(file\) (\S+)(?:\s.*)?')

def resource_table(dump):
    package_seen = False
    entries, names = {}, set()
    current = None
    for raw in dump.splitlines():
        line = raw.strip()
        if line.startswith('Package name='):
            m = PACKAGE_LINE.fullmatch(line)
            require(m is not None and m.group(1) == PACKAGE and m.group(2).lower() == '7f' and not package_seen, 'unexpected resource package')
            package_seen = True
            current = None
        elif line.startswith('type '):
            current = None
        elif line.startswith('resource '):
            m = RESOURCE_LINE.fullmatch(line)
            require(package_seen and m is not None, 'malformed resource entry')
            ident, name = m.group(1).lower(), m.group(2)
            require(ident.startswith('0x7f') and ident not in entries and name not in names, 'ambiguous resource mapping')
            names.add(name)
            entries[ident] = (name, [])
            current = entries[ident]
        elif current is not None and line.startswith('('):
            current[1].append(line)
        elif current is not None and current[0].startswith('xml/') and line and line != 'Flag disabled values:':
            raise ValueError('unrecognised XML resource value: '+line)
    require(package_seen and entries, 'unrecognised resource table')
    return entries

def xml_file(table, name):
    rows = [values for resource, values in table.values() if resource == name]
    require(len(rows) == 1 and len(rows[0]) == 1, 'missing or ambiguous XML resource: '+name)
    match = FILE.fullmatch(rows[0][0])
    require(match is not None, 'XML must map directly to one default binary XML file: '+name)
    path = match.group(1)
    # Release optimisation can shorten ZIP paths. Bind to logical identity.
    owners = [resource for resource, values in table.values() for value in values
              if (file := ANY_FILE.fullmatch(value)) and file.group(1) == path]
    require(owners == [name], 'ambiguous or shared XML resource file: '+name)
    return path

def compiled_manifest(text, table):
    node = parse(text)
    require(node.tag == 'manifest' and node.get('package') == PACKAGE, 'unexpected compiled manifest package')
    require(len(node.findall('application')) == 1, 'unexpected application count')
    for elem in node.iter():
        for key, value in list(elem.attrib.items()):
            if value.startswith('@'):
                match = REF.fullmatch(value)
                require(match is not None and match.group(1).lower() in table, 'unresolved or unknown compiled reference: '+value)
                elem.set(key, '@'+table[match.group(1).lower()][0])
    app = node.find('application')
    meta = [m for p in app.findall('provider') for m in p.findall('meta-data')
            if m.get(NS+'name') == 'android.support.FILE_PROVIDER_PATHS']
    require(len(meta) == 1 and meta[0].get(NS+'resource') == '@'+PROVIDER, 'FileProvider reference changed')
    xml_file(table, PROVIDER)
    return ET.tostring(node, encoding='unicode')

def apk_pair(tool, aapt2, before, after, out):
    """Compare matching compiled variants using SDK decoders and per-APK tables."""
    out.mkdir(parents=True, exist_ok=False)
    def run(executable, *args):
        return subprocess.run([str(executable),*map(str,args)],check=True,capture_output=True,text=True,timeout=120).stdout
    def inspect(apk, name):
        manifest = run(tool,'manifest','print',apk)
        (out/f'{name}-manifest.xml').write_text(manifest)
        dump = run(aapt2,'dump','resources',apk)
        (out/f'{name}-resources.txt').write_text(dump)
        table = resource_table(dump)
        return compiled_manifest(manifest,table),table
    b, bt = inspect(before,'before')
    a, at = inspect(after,'after')
    validate_manifest(b,a)
    for ref in REFS.values():
        name = ref[1:]
        require(not any(resource == name for resource,_ in bt.values()), 'unexpected baseline extraction resource')
        xml_file(at,name)
    def decoded_xml(apk, table, name, label):
        path = xml_file(table,name)
        with zipfile.ZipFile(apk) as z:
            entries=z.namelist()
            require(entries.count(path)==1,'missing/duplicate compiled resource: '+path)
            # The resource table rejects extra configurations even when
            # release optimisation hides their conventional filenames.
            conventional = 'res/'+name+'.xml'
            variants = [n for n in entries if n.startswith('res/xml') and n.endswith('/'+Path(conventional).name)]
            require(all(n == path for n in variants), 'alternate or unmapped conventional XML resource: '+name)
            data = z.read(path)
            require(len(data)>=8 and data[:2]==b'\x03\x00' and int.from_bytes(data[2:4],'little')==8
                    and int.from_bytes(data[4:8],'little')==len(data), 'invalid Android binary XML header or length: '+path)
        value=run(tool,'resources','xml','--file','/'+path,apk)
        (out/(label+'-'+name.split('/')[-1]+'.xml')).write_text(value)
        return value
    old_provider=decoded_xml(before,bt,PROVIDER,'before')
    new_provider=decoded_xml(after,at,PROVIDER,'after')
    require(canonical(parse(old_provider))==canonical(parse(new_provider)), 'FileProvider XML changed')
    validate_rules(*(decoded_xml(after,at,ref[1:],'after') for ref in REFS.values()))
    report={'status':'PASS_COMPILED_XML_ONLY','before_sha256':hashlib.sha256(before.read_bytes()).hexdigest(),'after_sha256':hashlib.sha256(after.read_bytes()).hexdigest(),'limits':'No runtime parser, transport, upgrade or physical evidence.'}
    (out/'result.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps(report))

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--source',type=Path)
    p.add_argument('--apkanalyzer',type=Path)
    p.add_argument('--aapt2',type=Path)
    p.add_argument('--before',type=Path)
    p.add_argument('--after',type=Path)
    p.add_argument('--out',type=Path)
    args=p.parse_args()
    if args.source is not None and not any([args.apkanalyzer,args.aapt2,args.before,args.after,args.out]):
        source(args.source)
    elif args.source is None and all([args.apkanalyzer,args.aapt2,args.before,args.after,args.out]):
        apk_pair(args.apkanalyzer,args.aapt2,args.before,args.after,args.out)
    else:
        p.error('choose --source or all five APK-pair arguments')
if __name__=='__main__':
    main()
