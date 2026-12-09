"""Generate complementary CI-only fixtures; never change source rules."""
import sys
import re
import xml.etree.ElementTree as ET
from pathlib import Path

DOMAINS = frozenset(("root","file","database","sharedpref","external","device_root","device_file","device_database","device_sharedpref"))
DOT = frozenset(("database","sharedpref","device_database","device_sharedpref"))
KINDS = {"rootonly":"root","externalonly":"external"}

def require(condition, message):
    if not condition:
        raise ValueError(message)

def validate(text, modern, omitted=None):
    root=ET.fromstring(text)
    require(root.tag==("data-extraction-rules" if modern else "full-backup-content") and not root.attrib,"wrong rule root")
    sections=list(root) if modern else [root]
    require([s.tag for s in sections]==(["cloud-backup","device-transfer"] if modern else ["full-backup-content"]),"wrong sections")
    for section in sections:
        require(not section.attrib and not (section.text or "").strip(),"invalid section")
        actual={}
        for x in section:
            require(x.tag=="exclude" and set(x.attrib)=={"domain","path"} and len(x)==0 and not (x.text or "").strip() and not (x.tail or "").strip(),"invalid rule")
            domain=x.get("domain")
            require(domain not in actual,"duplicate domain")
            actual[domain]=x.get("path")
        require(set(actual)==DOMAINS-({omitted} if omitted else set()),"wrong domain set")
        require(all(p==("." if d in DOT else "./") for d,p in actual.items()),"wrong path")

def variant(original, modern, kind):
    require(kind in KINDS,"unknown fixture")
    permitted=KINDS[kind]
    validate(original,modern)
    pattern=r'(?m)^[ \t]*<exclude domain="'+permitted+r'" path="\./" />\n'
    out,count=re.subn(pattern,"",original)
    require(count==(2 if modern else 1),"unexpected XML layout")
    validate(out,modern,permitted)
    return out

if __name__=="__main__":
    if len(sys.argv)!=4:
        raise SystemExit("kind source destination required")
    kind,src,dst=sys.argv[1],Path(sys.argv[2]),Path(sys.argv[3])
    if src.name not in ("ordinary_backup_rules.xml","ordinary_data_extraction_rules.xml") or dst.name!=src.name:
        raise SystemExit("unknown rule filename")
    expected=(Path("build/extraction-transport")/kind/"res/xml"/src.name).resolve()
    require(dst.resolve()==expected and kind in KINDS and not dst.exists(),"refuse non-fixture or existing destination")
    require(src.resolve()==(Path("app/src/main/res/xml")/src.name).resolve(),"unexpected production source")
    dst.write_text(variant(src.read_text(),src.name=="ordinary_data_extraction_rules.xml",kind),encoding="utf-8")
