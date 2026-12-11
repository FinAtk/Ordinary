import sys, zipfile, hashlib
from pathlib import Path
def digest(data):return hashlib.sha256(data).hexdigest()
a,b=map(Path,sys.argv[1:])
with zipfile.ZipFile(a) as x,zipfile.ZipFile(b) as y:
    assert x.testzip() is None and y.testzip() is None,"APK CRC failure"
    assert len(x.namelist())==len(set(x.namelist())) and len(y.namelist())==len(set(y.namelist())),"Duplicate APK members"
    print("Entry order equal:",x.namelist()==y.namelist())
    for name in sorted(set(x.namelist())|set(y.namelist())):
        if name not in x.namelist() or name not in y.namelist():
            print("MEMBERSHIP",name);continue
        i,j=x.getinfo(name),y.getinfo(name)
        if digest(x.read(name))!=digest(y.read(name)):print("CONTENT",name)
        if (i.date_time,i.compress_type,i.extra,i.external_attr,i.header_offset)!=(j.date_time,j.compress_type,j.extra,j.external_attr,j.header_offset):
            print("ZIP_METADATA",name)
print("Signed APK SHA256:",digest(a.read_bytes()),digest(b.read_bytes()))
