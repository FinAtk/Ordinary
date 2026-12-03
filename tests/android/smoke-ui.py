import re, subprocess, sys, time, xml.etree.ElementTree as ET
from pathlib import Path
serial, output, stage = sys.argv[1:]
out = Path(output)
pkg = "org.relay.home"
def adb(*args):
    return subprocess.check_output(["adb", "-s", serial, *args], text=True, timeout=35)
def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/ordinary-smoke.xml")
    return adb("shell", "cat", "/sdcard/ordinary-smoke.xml")
def wait_for(label):
    for _ in range(8):
        try:
            xml = dump()
            nodes = list(ET.fromstring(xml).iter("node"))
            found = [n for n in nodes if n.get("package") == pkg and
                     (n.get("text") == label or n.get("content-desc") == label or
                      (n.get("content-desc") or "").startswith(label + ", "))]
            if found:
                return xml, found[0]
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        time.sleep(1)
    raise AssertionError("Ordinary UI did not show " + label)
def tap(label):
    _, node = wait_for(label)
    x1,y1,x2,y2 = map(int,re.findall(r"\d+",node.get("bounds")))
    adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))
def save(name, label):
    xml,_ = wait_for(label)
    (out / (stage+"-"+name+".xml")).write_text(xml)
save("home","Phone")
if stage == "initial":
    tap("Organiser")
    save("organiser","Notes")
    tap("Notes")
    save("notes","Notes")
    adb("shell","input","keyevent","KEYCODE_BACK")
    save("back","Organiser")
    adb("shell","input","keyevent","KEYCODE_BACK")
    save("return","Phone")
