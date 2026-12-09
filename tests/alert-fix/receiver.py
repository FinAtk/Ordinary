"""Non-required Android diagnostic, synthetic data on a fresh disposable AOSP emulator only.

Execute the real reset receiver with a verified due-pending snapshot. The snapshot
models an interrupted/undelivered registration; it does NOT prove actual process
death at a registration instruction or a device powered off across the due instant.
A clean ordinary launch is the positive control. No production hooks or real calls.
"""
import datetime as dt
import hashlib
import json
import re
import subprocess
import time
import uuid
import xml.etree.ElementTree as ET
from pathlib import Path

PKG="org.relay.home"
OUT=Path("build/alert-fix/receiver")
OUT.mkdir(parents=True, exist_ok=True)
devices=subprocess.check_output(["adb","devices"],text=True)
serials=re.findall(r"^(emulator-\d+)\s+device$",devices,re.M)
assert len(serials)==1,"Require exactly one disposable emulator"
SERIAL=serials[0]
def adb(*args, data=None, timeout=60):
    return subprocess.check_output(["adb","-s",SERIAL,*args],input=data,text=True,stderr=subprocess.STDOUT,timeout=timeout).strip()
def sh(*args):
    return adb("shell",*args)
def wait(pred,label,seconds=60):
    until=time.monotonic()+seconds
    while time.monotonic()<until:
        if pred():return
        time.sleep(1)
    raise AssertionError("NOT REACHED: "+label)
def write(path,text):
    adb("shell","-T",f"run-as {PKG} sh -c 'cat > {path}'",data=text)
def prefs():
    xml=sh("run-as",PKG,"cat","shared_prefs/ordinary_reminder_alarm.xml")
    return {e.attrib["name"]:e.attrib.get("value",e.text or "") for e in ET.fromstring(xml)}
def epoch():
    return int(sh("date","+%s"))
def local(at):
    return dt.datetime.fromtimestamp(at,dt.timezone.utc).replace(tzinfo=None).isoformat(timespec="seconds")
def start():
    assert "Status: ok" in sh("am","start","-W","-n",PKG+"/.HomeActivity","-a","android.intent.action.MAIN")
def pid():
    try:return sh("pidof",PKG)
    except subprocess.CalledProcessError as e:
        if e.returncode==1:return ""
        raise
def notice():
    dump=sh("dumpsys","notification")
    if "Notification List:" not in dump:raise AssertionError("Notification List unavailable")
    for line in dump.split("Notification List:",1)[1].splitlines():
        if line.strip() and len(line)-len(line.lstrip())<=2:break
        if "NotificationRecord(" in line and re.search(r"pkg=org\.relay\.home\b.*?\bid=702\b",line):return True
    return False
def save(case,phase):
    for name,args in [("alarm",("dumpsys","alarm")),("notification",("dumpsys","notification")),("activity",("dumpsys","activity","activities")),("package",("dumpsys","package",PKG)),("logcat",("logcat","-d","-t","800"))]:
        (OUT/f"{case}-{phase}-{name}.txt").write_text(sh(*args))
    (OUT/f"{case}-{phase}-prefs.json").write_text(json.dumps(prefs(),indent=2))
def zone(id):
    sh("cmd","alarm","set-timezone",id)
    wait(lambda:sh("getprop","persist.sys.timezone")==id,"timezone "+id)
    assert sh("date","+%z")=="+0000","Fixture requires identical UTC offsets"
def seed(case):
    # Clear only isolated synthetic state. Start once to clear Android stopped
    # flag and initialise app; background and kill (NOT force-stop) before
    # writing a verified snapshot. No HomeActivity resume after planting until
    # positive-control case, because reconcile(false) would consume pending.
    assert "Success" in sh("pm","clear",PKG)
    if api>=33:sh("pm","grant",PKG,"android.permission.POST_NOTIFICATIONS")
    if api>=31:sh("cmd","appops","set",PKG,"SCHEDULE_EXACT_ALARM","allow")
    start()
    sh("input","keyevent","KEYCODE_HOME")
    wait(lambda:PKG+"/.HomeActivity" not in "\n".join(l for l in sh("dumpsys","activity","activities").splitlines() if "mResumedActivity:" in l or "topResumedActivity=" in l),"stock Home foreground")
    sh("am","kill",PKG)
    wait(lambda:not pid(),"background process killed without force-stop")
    p=sh("dumpsys","package",PKG)
    assert re.search(r"User 0:.*\bstopped=false\b",p),"Package stopped or flag unavailable"
    sh("run-as",PKG,"mkdir","-p","files/organiser","shared_prefs")
    at=epoch()-15
    later=at+900
    ids=[str(uuid.uuid4()),str(uuid.uuid4())]
    lines=["schema=1","count=2"]
    for i,(id,when) in enumerate(zip(ids,(at,later))):
        for k,v in {"id":id,"kind":"REMINDER","title":f"Diagnostic {i}","body":"","when":local(when),"carrier":"","done":"false"}.items():
            lines.append(f"{i}.{k}={v}")
    body="# ordinary-store-integrity-v1\n"+"\n".join(lines)+"\n"
    write("files/organiser/entries.properties",body+"# ordinary-sha256="+hashlib.sha256(body.encode("ascii")).hexdigest()+"\n")
    write("shared_prefs/relay.xml",'<map><boolean name="reminders.enabled" value="true"/><boolean name="reminders.precise" value="true"/></map>')
    write("shared_prefs/ordinary_reminder_alarm.xml",f'<map><long name="pending" value="{at*1000}"/><long name="token" value="70000"/><string name="scheduledMode">precise</string></map>')
    assert not pid(),"App restarted during fixture setup"
    assert prefs().get("pending")==str(at*1000) and not prefs().get("ledger.v1") and not prefs().get("outbox.v1")
    assert not notice(),"Unexpected pre-existing notification"
    (OUT/f"{case}-fixture.json").write_text(json.dumps({"api":api,"ids":ids,"due":at,"sentinel":later,"seeded_pending":True},indent=2))
    save(case,"before")
    assert not pid(),"Receiver consumed fixture before trigger"
    return ids[0],later
def observe(case,id,later):
    wait(lambda:prefs().get("pending")==str(later*1000) and int(prefs().get("token","0"))>70000,"real reconciliation scheduled future sentinel",120)
    wait(lambda:"org.relay.home.REMINDER_FIRE" in sh("dumpsys","alarm"),"sentinel registered")
    # Give the receiver time to finish posting. No new reconciliation during observation.
    time.sleep(5)
    s=prefs()
    posted=notice()
    marked=any(row.startswith(id+"|") for row in s.get("ledger.v1","").splitlines())
    save(case,"after")
    if s.get("error")=="true" or s.get("outbox.v1"):
        result="INCONCLUSIVE_OPERATIONAL_ERROR_OR_UNPOSTED_OUTBOX"
    elif not marked and not posted:
        result="LOSS_REPRODUCED"
    elif marked and posted:
        result="DELIVERED"
    else:
        result="INCONCLUSIVE_MARK_NOTIFICATION_MISMATCH"
    print(f"API {api} {case}: {result}",flush=True)
    return result

api=int(sh("getprop","ro.build.version.sdk"))
assert api in (29,35)
assert not sh("pm","list","packages",PKG),"Fresh emulator required"
original=sh("getprop","persist.sys.timezone")
assert original,"Original timezone unavailable"
results={}
try:
    assert "Success" in adb("install","app/build/outputs/apk/debug/app-debug.apk")
    zone("Etc/UTC")
    id,later=seed("ordinary-launch-control")
    start()
    results["ordinary-launch-control"]=observe("ordinary-launch-control",id,later)
    assert results["ordinary-launch-control"]=="DELIVERED","Positive control failed; cannot classify reset loss"
    id,later=seed("same-offset-timezone-reset")
    zone("Etc/GMT")
    results["same-offset-timezone-reset"]=observe("same-offset-timezone-reset",id,later)
    assert results["same-offset-timezone-reset"] in ("LOSS_REPRODUCED","DELIVERED"),"Time-zone diagnostic inconclusive"
    # Return to UTC before clearing/seeding. Real BOOT_COMPLETED receiver,
    # with a synthetic already-due pending snapshot, not a timed power-off test.
    zone("Etc/UTC")
    id,later=seed("boot-reset-due-snapshot")
    adb("reboot")
    adb("wait-for-device",timeout=180)
    wait(lambda:sh("getprop","sys.boot_completed")=="1","boot complete",180)
    sh("input","keyevent","KEYCODE_WAKEUP")
    sh("wm","dismiss-keyguard")
    results["boot-reset-due-snapshot"]=observe("boot-reset-due-snapshot",id,later)
    assert results["boot-reset-due-snapshot"] in ("LOSS_REPRODUCED","DELIVERED"),"Boot diagnostic inconclusive"
finally:
    (OUT/"results.json").write_text(json.dumps({"api":api,"cases":results},indent=2))
    # No user data: disposable installed test app and timezone only.
    sh("am","force-stop",PKG)
    sh("cmd","alarm","set-timezone",original)
    wait(lambda:sh("getprop","persist.sys.timezone")==original,"restore original timezone")
assert all(v=="DELIVERED" for v in results.values()) and len(results)==3, "Due-alert regression: "+json.dumps(results)
print("PASS real reset receiver due-alert regression",flush=True)
