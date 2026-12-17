import os
import re, subprocess, sys, time, xml.etree.ElementTree as ET
from pathlib import Path
from smoke_helpers import adb_checked, dump_xml
serial, output, stage = sys.argv[1:]
out = Path(output)
pkg = "org.relay.home"
def adb(*args):
    return adb_checked(serial, *args, timeout=35)
def dump():
    return dump_xml(adb, "/sdcard/ordinary-smoke.xml", out / (stage+"-last.xml"))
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

    # Verify the current cumulative camera/Home implementation, not merely
    # successful startup. Only synthetic data and an isolated emulator are used.
    def scroll_to(label, detail=None, require_clickable=True):
        # Search from the current viewport, then both directions if needed.
        for direction in (1, -1, 1):
            for _ in range(12):
                xml=dump()
                tree=ET.fromstring(xml)
                parents={child:parent for parent in tree.iter() for child in parent}
                for node in tree.iter("node"):
                    desc=node.get("content-desc") or ""
                    parent=parents.get(node)
                    native_item=(node.get("resource-id")=="android:id/text1"
                                 and node.get("class")=="android.widget.TextView"
                                 and parent is not None
                                 and parent.get("resource-id")=="android:id/select_dialog_listview"
                                 and parent.get("package")==pkg and parent.get("enabled")=="true")
                    if node.get("package")!=pkg or node.get("enabled")!="true" or (require_clickable and node.get("clickable")!="true" and not native_item):
                        continue
                    if detail is None:
                        matches=desc==label or desc.startswith(label+", ") or node.get("text")==label or (node.get("class")=="android.widget.Button" and (node.get("text") or "").casefold()==label.casefold())
                    else:
                        matches=desc==label+", "+detail
                    if matches:
                        x1,y1,x2,y2=map(int,re.findall(r"\d+",node.get("bounds")))
                        if x2>x1 and y2-y1>=(24 if require_clickable else 16):
                            return node
                sc=next((n for n in ET.fromstring(xml).iter("node") if n.get("class")=="android.widget.ScrollView" and n.get("scrollable")=="true"),None)
                if sc is None: break
                x1,y1,x2,y2=map(int,re.findall(r"\d+",sc.get("bounds")))
                x=(x1+x2)//2
                top=y1+(y2-y1)//5
                bottom=y2-(y2-y1)//5
                start,end=(bottom,top) if direction==1 else (top,bottom)
                adb("shell","input","swipe",str(x),str(start),str(x),str(end),"350")
                time.sleep(.3)
        raise AssertionError("Scrollable UI did not show "+label+(" / "+detail if detail else ""))
    def click(label, detail=None):
        n=scroll_to(label,detail)
        x1,y1,x2,y2=map(int,re.findall(r"\d+",n.get("bounds")))
        adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))
    def home():
        result=adb("shell","am","start","-W","-n",pkg+"/.HomeActivity","-a","android.intent.action.MAIN")
        assert "Status: ok" in result,result
        wait_for("Phone")
    def tools():
        home()
        click("Tools","Utilities and settings")
        wait_for("Tools")
    def layout():
        tools()
        click("Ordinary settings")
        wait_for("Settings")
        click("Home layout","Choose and reorder shortcuts")
        wait_for("Home layout")
    def camera_page():
        tools()
        click("Camera","Photographs and video")
        wait_for("Take a photograph")
    def handlers(action):
        result=adb("shell","cmd","package","query-activities","--brief","-a",action)
        return set(re.findall(r"([a-zA-Z0-9_.]+)/[a-zA-Z0-9_.$]+",result))
    def foreground(allowed):
        for _ in range(12):
            data=adb("shell","dumpsys","activity","activities")
            lines=[l for l in data.splitlines() if "mResumedActivity:" in l or "topResumedActivity=" in l]
            if any(re.search(r"\b"+re.escape(p)+r"/",line) for p in allowed for line in lines):
                return
            time.sleep(1)
        raise AssertionError("Expected external foreground package(s): "+str(sorted(allowed)))
    # Default camera and video handoffs. Do not press the shutter or record.
    for label,action in (("Take a photograph","android.media.action.STILL_IMAGE_CAMERA"),("Record video","android.media.action.VIDEO_CAMERA")):
        camera_page()
        available=handlers(action)
        click(label)
        if available:
            foreground(available)
            print("PASS "+label+" external activity: "+str(sorted(available)),flush=True)
        elif label=="Take a photograph":
            wait_for("Choose Camera")
            print("PASS no photo handler: application chooser",flush=True)
        else:
            wait_for("No compatible video camera. Try your selected camera app.")
            print("PASS no video handler: explicit fallback",flush=True)
        # AOSP Camera can crash after a successful external handoff. On API 29
        # the retained hierarchy showed a system "Camera keeps stopping" modal,
        # not missing Ordinary navigation. Close only that documented external
        # crash dialog, then require the original Home assertion unchanged.
        try:
            home()
        except AssertionError:
            xml=dump()
            nodes=list(ET.fromstring(xml).iter("node"))
            modal=any(n.get("package")=="android" and n.get("text")=="Camera keeps stopping" for n in nodes)
            close=next((n for n in nodes if n.get("package")=="android" and n.get("text")=="Close app"
                        and n.get("enabled")=="true" and n.get("clickable")=="true"),None)
            crashes=adb("logcat","-b","crash","-d")
            if not modal or close is None or "Process: com.android.camera2," not in crashes:
                raise
            assert "Process: org.relay.home," not in crashes, "Ordinary crashed during camera handoff"
            (out / (stage+"-external-camera-crash.xml")).write_text(xml)
            (out / (stage+"-external-camera-crash.txt")).write_text(crashes)
            x1,y1,x2,y2=map(int,re.findall(r"\d+",close.get("bounds")))
            assert x2>x1 and y2>y1,"Invalid external crash dialog bounds"
            print("EXTERNAL CAMERA FAILURE: native camera crashed after handoff; validating user recovery, not camera capture",flush=True)
            adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))
            home()
            print("PASS Home/Phone reachable after dismissing external camera crash",flush=True)
    # Safety regression: prove the visible Phone shortcut actually opens the
    # ordinary phone screen after external app handoffs; then use the native
    # dialler without entering a number or placing any call.
    home()
    tap_and_verify("Phone","Phone","Dial a number")
    click("Dial a number")
    wait_for("Open native dialler")
    available=handlers("android.intent.action.DIAL")
    assert available,"No native dialler handler in test emulator"
    click("Open native dialler")
    foreground(available)
    home()
    print("PASS Phone shortcut and native dialler reachable after camera handoffs",flush=True)
    camera_page()
    click("Choose camera application")
    save("camera-chooser","Use device default")
    click("Use device default")
    wait_for("Take a photograph")
    # Add an optional shortcut, move it above Connectivity, restart and restore.
    layout()
    click("Camera","Add to Home")
    click("Camera","Position 8")
    wait_for("Move up")
    click("Move up")
    scroll_to("Camera","Position 7")
    home()
    scroll_to("Camera")
    adb("shell","am","force-stop",pkg)
    home()
    scroll_to("Camera")
    layout()
    scroll_to("Camera","Position 7")
    click("Camera","Position 7")
    wait_for("Remove from Home")
    click("Remove from Home")
    scroll_to("Camera","Add to Home")
    click("Restore default layout")
    wait_for("Restore default home?")
    click("Restore")
    scroll_to("Phone","Position 1")
    scroll_to("Camera","Add to Home")
    home()
    scroll_to("Tools","Utilities and settings")
    home()
    print("PASS configurable Home add, reorder, restart persistence, remove and restore",flush=True)

    if os.environ.get("ORDINARY_INFORMATIONAL_HOME")=="1":
        # HomeActivity characterisation before any decomposition: no permission
        # grants, contact writes, message sends, calls, or external invitations.
        # Exercise the same live controls and native Back stack on a clean install.
        home()
        click("Phone")
        wait_for("Dial a number")
        click("Browse device contacts","Optional read-only access")
        save("characterise-contacts-ungranted","Allow read-only contact access")
        assert find(dump(),"Find a contact") is None,"Contacts read UI exposed without permission"
        adb("shell","input","keyevent","KEYCODE_BACK")
        save("characterise-contacts-back","Dial a number")
        home()
        click("Messages")
        save("characterise-local-correspondence","New person")
        click("Join FaceTime call","Invitation link only")
        save("characterise-facetime-invitation","Open invitation")
        # Empty invitation is rejected in-place; no browser or Apple service opened.
        click("Open invitation")
        wait_for("Open invitation")
        data=adb("shell","dumpsys","activity","activities")
        resumed=[l for l in data.splitlines() if "mResumedActivity:" in l or "topResumedActivity=" in l]
        assert any(pkg+"/" in l for l in resumed),"Empty invitation left Ordinary"
        adb("shell","input","keyevent","KEYCODE_BACK")
        save("characterise-facetime-back","New person")
        home()
        click("Applications","Browse applications in this profile")
        def directory_field():
            xml,_=wait_for("Find application")
            root=ET.fromstring(xml)
            labels=[n for n in root.iter("node") if n.get("package")==pkg and n.get("class")=="android.widget.TextView" and n.get("text")=="Find application"]
            fields=[n for n in root.iter("node") if n.get("package")==pkg and n.get("class")=="android.widget.EditText" and n.get("enabled")=="true"]
            assert len(labels)==1 and len(fields)==1,"Expected separate directory label and unique editable field"
            for node in (labels[0],fields[0]):
                x1,y1,x2,y2=map(int,re.findall(r"\d+",node.get("bounds")))
                assert x2>x1 and y2>y1,"Directory label or field not visible"
            return fields[0]
        field_node=directory_field()
        x1,y1,x2,y2=map(int,re.findall(r"\d+",field_node.get("bounds")))
        assert x2>x1 and y2>y1,"Invalid directory input bounds"
        adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))
        fixture="OrdinaryNoMatchingAppFixtureXYZZY"
        adb("shell","input","text",fixture)
        wait_for(fixture,edit_text=True)
        # Results may be below the keyboard on a short viewport. Require the actual empty label.
        scroll_to("No matching applications.",require_clickable=False)
        save("characterise-directory-filter","No matching applications.")
        home()
        click("Applications","Browse applications in this profile")
        reset_field=directory_field()
        assert (reset_field.get("text") or "")=="","Home reset did not clear directory search"
        save("characterise-directory-reset","Find application")
        scroll_to("All applications · All letters",require_clickable=False)
        save("characterise-directory-default-scope","All applications · All letters")
        click("Directory options")
        click("Include recessed applications")
        scroll_to("Including recessed apps · All letters",require_clickable=False)
        save("characterise-directory-included","Including recessed apps · All letters")
        click("Directory options")
        click("Exclude recessed applications")
        scroll_to("All applications · All letters",require_clickable=False)
        save("characterise-directory-restored-scope","All applications · All letters")
        home()
        print("PASS HomeActivity characterisation: denied contacts, invitation-only rejection, native Back and directory reset",flush=True)
