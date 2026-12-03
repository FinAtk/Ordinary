import re, subprocess, sys, time, xml.etree.ElementTree as ET
from pathlib import Path
serial, output, stage = sys.argv[1:]
out = Path(output)
pkg = "org.relay.home"
def adb(*args):
    return subprocess.check_output(["adb", "-s", serial, *args], text=True, timeout=35)
def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/ordinary-smoke.xml")
    xml = adb("shell", "cat", "/sdcard/ordinary-smoke.xml")
    (out / (stage+"-last.xml")).write_text(xml)
    return xml
def find(xml, label, clickable=False):
    nodes = ET.fromstring(xml).iter("node")
    return next((n for n in nodes if n.get("package") == pkg
                 and (not clickable or n.get("clickable") == "true")
                 and (n.get("text") == label or (n.get("class") == "android.widget.Button" and (n.get("text") or "").casefold() == label.casefold()) or n.get("content-desc") == label
                      or (n.get("content-desc") or "").startswith(label + ", "))), None)
def wait_for(label, attempts=8, clickable=False, dialog_gone=False, edit_text=False):
    for _ in range(attempts):
        try:
            xml = dump()
            node = find(xml, label, clickable)
            if node is not None and (not edit_text or node.get("class") == "android.widget.EditText") and (not dialog_gone or find(xml,"Capture shared text?") is None):
                return xml, node
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        time.sleep(1)
    raise AssertionError("Ordinary UI did not show " + label)
def tap_and_verify(label, source, destination, dialog_gone=False, edit_text=False):
    # API 35 first-launch configuration changes can recreate the input window.
    # Retry a dropped tap only while the original screen is still visible.
    for attempt in range(3):
        _, node = wait_for(label, clickable=True)
        x1,y1,x2,y2 = map(int,re.findall(r"\d+",node.get("bounds")))
        assert x2 > x1 and y2 > y1, "Invalid tap bounds"
        adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))
        try:
            wait_for(destination, attempts=3, dialog_gone=dialog_gone, edit_text=edit_text)
            return
        except AssertionError:
            xml = dump()
            if find(xml, source) is None or find(xml, label, True) is None:
                raise AssertionError("Unexpected screen after tapping "+label)
            print("Retry: "+label+" did not navigate; original screen remains", flush=True)
    raise AssertionError("Navigation failed: "+label+" -> "+destination)
def save(name, label):
    xml,_ = wait_for(label)
    (out / (stage+"-"+name+".xml")).write_text(xml)
save("home","Phone")
if stage == "initial":
    tap_and_verify("Organiser","Phone","Notes")
    save("organiser","Notes")
    tap_and_verify("Notes","Shopping","New note")
    save("notes","New note")
    adb("shell","input","keyevent","KEYCODE_BACK")
    save("back","Shopping")
    adb("shell","input","keyevent","KEYCODE_BACK")
    save("return","Phone")

    # Use synthetic text only. Exercise cold and warm incoming SEND intents
    # without granting any runtime permission or writing app-private files.
    def share(value):
        result=adb("shell","am","start","-W","-n",pkg+"/.HomeActivity",
                   "-a","android.intent.action.SEND","-t","text/plain",
                   "--es","android.intent.extra.TEXT",value)
        assert "Status: ok" in result, result
        wait_for("Capture shared text?")
    adb("shell","am","force-stop",pkg)
    share("OrdinarySmokeCapture")
    save("share-cold-review","Review")
    tap_and_verify("Review","Capture shared text?","OrdinarySmokeCapture", dialog_gone=True, edit_text=True)
    save("share-accepted","OrdinarySmokeCapture")
    share("OrdinarySmokeReplacement")
    save("share-warm-replace","Replace and review")
    tap_and_verify("Cancel","Capture shared text?","OrdinarySmokeCapture", dialog_gone=True, edit_text=True)
    save("share-cancelled","OrdinarySmokeCapture")
    share("OrdinarySmokeReplacement")
    tap_and_verify("Replace and review","Capture shared text?","OrdinarySmokeReplacement", dialog_gone=True, edit_text=True)
    save("share-replaced","OrdinarySmokeReplacement")
    adb("shell","am","force-stop",pkg)
    share("OrdinarySmokeReplacement")
    # Sharing the same text after process death must not ask to replace it.
    save("share-persisted","Review")
    tap_and_verify("Review","Capture shared text?","OrdinarySmokeReplacement", dialog_gone=True, edit_text=True)
    adb("shell","am","start","-W","-n",pkg+"/.HomeActivity","-a","android.intent.action.MAIN")
    save("share-return-home","Phone")
    print("PASS cold/warm share, explicit replacement, cancellation and persistence", flush=True)
