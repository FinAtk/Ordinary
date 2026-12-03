"""Real alarm smoke on a fresh disposable AOSP emulator. No physical-device use.
Fixtures are synthetic and installed with debug run-as, not a production API.
"""
import datetime as dt
import hashlib
import re
import subprocess
import time
import uuid
import xml.etree.ElementTree as ET
from pathlib import Path

PKG = "org.relay.home"
APK = "app/build/outputs/apk/debug/app-debug.apk"
OUT = Path("build/reminder-smoke")
OUT.mkdir(parents=True, exist_ok=True)
devices = subprocess.check_output(["adb", "devices"], text=True)
serials = re.findall(r"^(emulator-\d+)\s+device$", devices, re.M)
assert len(serials) == 1, "Exactly one running emulator required"
SERIAL = serials[0]

def adb(*args, data=None, timeout=60):
    return subprocess.check_output(["adb", "-s", SERIAL, *args], input=data, text=True, timeout=timeout, stderr=subprocess.STDOUT).strip()

def shell(*args):
    return adb("shell", *args)

def write(relative, data):
    # Paths below are fixed test paths, never derived from user input.
    adb("shell", "-T", f"run-as {PKG} sh -c 'cat > {relative}'", data=data)

def store_payload(lines):
    payload="# ordinary-store-integrity-v1\n"+"\n".join(lines)+"\n"
    return payload+"# ordinary-sha256="+hashlib.sha256(payload.encode("ascii")).hexdigest()+"\n"

def write_store(lines):
    write("files/organiser/entries.properties",store_payload(lines))

def state():
    try:
        tree = ET.fromstring(shell("run-as", PKG, "cat", "shared_prefs/ordinary_reminder_alarm.xml"))
        return {e.attrib["name"]: e.attrib.get("value", e.text if e.text is not None else "") for e in tree}
    except (subprocess.CalledProcessError, ET.ParseError):
        return {}

def wait_for(predicate, name, seconds=60):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        try:
            result = predicate()
        except subprocess.CalledProcessError as exc:
            print("Transient adb query: " + str(exc.output), flush=True)
            result = None
        if result:
            print("PASS " + name, flush=True)
            return result
        time.sleep(1)
    raise AssertionError("Timed out: " + name)

def epoch():
    return int(shell("date", "+%s"))

def local(at):
    offset = shell("date", "+%z")
    zone = dt.datetime.strptime(offset, "%z").tzinfo
    return dt.datetime.fromtimestamp(at, zone).replace(tzinfo=None).isoformat(timespec="seconds")

def start():
    result = shell("am", "start", "-W", "-n", PKG + "/.HomeActivity", "-a", "android.intent.action.MAIN")
    assert "Status: ok" in result, result

def scheduler(mode, at):
    s = state()
    if s.get("scheduledMode") == mode and int(s.get("pending", "-1")) == at * 1000:
        return s
    return None

def alarm_present():
    return "org.relay.home.REMINDER_FIRE" in shell("dumpsys", "alarm")

def posted():
    dump = shell("dumpsys", "notification")
    # Only the current Notification List, not the historical archive.
    active = dump.split("Notification List:", 1)
    if len(active) != 2:
        raise AssertionError("Cannot identify active notification list")
    lines = active[1].splitlines()
    for line in lines:
        if line.strip() and len(line)-len(line.lstrip()) <= 2:
            break
        if "NotificationRecord(" in line and re.search(r"pkg=org\.relay\.home\b.*?\bid=702\b", line):
            return True
    return False

def fixture(at, recurrence_at, enabled=True, precise=True):
    # A past reminder, one future reminder and two daily events; only one event
    # is explicitly opted in. The earlier unselected event must not be scheduled.
    shell("am", "force-stop", PKG)
    shell("run-as", PKG, "mkdir", "-p", "files/organiser", "shared_prefs")
    ids = [str(uuid.uuid4()) for _ in range(4)]
    records = [
        ("REMINDER", at - 86400, False),
        ("REMINDER", at, False),
        ("EVENT_DAILY", at + 15, False),
        ("EVENT_DAILY", recurrence_at, False),
    ]
    lines = ["schema=1", "count=4"]
    for i, (kind, when, done) in enumerate(records):
        prefix = str(i) + "."
        for k, v in {"id": ids[i], "kind": kind, "title": f"Synthetic {i}",
                     "body": "", "when": local(when), "carrier": "",
                     "done": str(done).lower()}.items():
            lines.append(prefix + k + "=" + v)
    write_store(lines)
    write("shared_prefs/relay.xml",
          '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>'
          '<map><boolean name="reminders.enabled" value="' + str(enabled).lower() + '" />'
          '<boolean name="reminders.precise" value="' + str(precise).lower() + '" />'
          '<set name="reminders.localEvents"><string>' + ids[3] + '</string></set></map>')
    # Clear only the test scheduler state, never real user data.
    shell("run-as", PKG, "rm", "-f", "shared_prefs/ordinary_reminder_alarm.xml")

api = int(shell("getprop", "ro.build.version.sdk"))
assert api in (29, 35), api
assert not shell("pm", "list", "packages", PKG).strip(), "Fresh emulator must not have Ordinary installed"
deep_was_disabled = False
try:
    assert "Success" in adb("install", APK)
    # Denied notification permission must prevent scheduling, while preserving records.
    at = epoch() + 90
    recurring = at + 600
    fixture(at, recurring)
    if api >= 33:
        shell("pm", "revoke", PKG, "android.permission.POST_NOTIFICATIONS")
        start()
        assert not posted()
        assert state().get("pending") is None
        print("PASS notification denial leaves no pending alert", flush=True)
        shell("pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    if api >= 31:
        shell("cmd", "appops", "set", PKG, "SCHEDULE_EXACT_ALARM", "deny")
        at = epoch() + 90
        recurring = at + 600
        fixture(at, recurring)
        start()
        wait_for(lambda: scheduler("approximate", at), "exact access denied: approximate fallback")
        wait_for(alarm_present, "approximate alarm registered with Android")
        shell("cmd", "appops", "set", PKG, "SCHEDULE_EXACT_ALARM", "allow")
    # Fresh future fixture, precise scheduling; no live records are touched.
    at = epoch() + 60
    recurring = at + 600
    fixture(at, recurring)
    start()
    wait_for(lambda: scheduler("precise", at), "precise alarm selected")
    wait_for(alarm_present, "precise alarm registered with Android")
    assert not posted(), "Stale notification appeared before the future trigger"
    # Check delivery while the app is backgrounded, screen off and idle.
    shell("input", "keyevent", "KEYCODE_HOME")
    shell("dumpsys", "battery", "unplug")
    shell("input", "keyevent", "KEYCODE_SLEEP")
    # Use the documented dumpsys command, which also works on older AOSP
    # images. Do not treat command success alone as evidence of deep idle.
    idle = shell("dumpsys", "deviceidle")
    (OUT / "deviceidle-before.txt").write_text(idle)
    # Some emulator system images ship with deep idle disabled. Enable only
    # the platform test mode, never whitelist Ordinary or exempt its alarms.
    deep_was_disabled = bool(re.search(r"\bmDeepEnabled=false\b", idle))
    if deep_was_disabled:
        print("enable deep idle: "+shell("dumpsys", "deviceidle", "enable", "deep"), flush=True)
    try:
        print("force-idle: "+shell("dumpsys", "deviceidle", "force-idle"), flush=True)
    except subprocess.CalledProcessError as exc:
        print("force-idle failed: "+str(exc.output), flush=True)
        raise
    wait_for(lambda: re.search(r"\bmState=IDLE\b", shell("dumpsys", "deviceidle")), "deep Doze entered", 30)
    wait_for(posted, "actual local notification posted during Doze", 180)
    # Scheduler must skip the unselected daily event and advance to opted-in event.
    wait_for(lambda: scheduler("precise", recurring), "next opted-in recurring occurrence scheduled")
    old_token = int(state()["token"])
    shell("dumpsys", "deviceidle", "unforce")
    shell("dumpsys", "battery", "reset")
    adb("reboot")
    adb("wait-for-device", timeout=180)
    wait_for(lambda: shell("getprop", "sys.boot_completed") == "1", "reboot completed", 180)
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    # Do not start Ordinary: BOOT_COMPLETED must restore the future schedule.
    wait_for(lambda: scheduler("precise", recurring) and int(state()["token"]) > old_token,
             "boot receiver restored future event", 120)
    wait_for(alarm_present, "alarm registered after reboot")
    assert not posted(), "Stale notification replayed after reboot"
    assert state().get("ledger.v1"), "Delivered occurrence watermark lost on reboot"
    # Simulate a process killed between the durable reservation and notification
    # submission. Also simulate a clock rollback with a previously reserved future
    # local occurrence. This manipulates only the disposable app's debug fixture.
    shell("am", "force-stop", PKG)
    current = epoch()
    due_at, already_delivered, sentinel = current-10, current+180, current+360
    ids = [str(uuid.uuid4()) for _ in range(3)]
    lines = ["schema=1", "count=3"]
    for i, at in enumerate((due_at, already_delivered, sentinel)):
        for k,v in {"id":ids[i],"kind":"REMINDER","title":f"Recovery {i}","body":"",
                    "when":local(at),"carrier":"","done":"false"}.items():
            lines.append(f"{i}.{k}={v}")
    write_store(lines)
    ledger = ids[0]+"|"+local(due_at)+"\n"+ids[1]+"|"+local(already_delivered)
    batch = str(uuid.uuid4())
    root=ET.Element("map")
    for name,value in (("ledger.v1",ledger),("outbox.v1",ids[0]+"|"+local(due_at)),("outbox.batch",batch)):
        ET.SubElement(root,"string",name=name).text=value
    ET.SubElement(root,"long",name="outbox.created",value=str(current*1000))
    ET.SubElement(root,"long",name="token",value="10000")
    write("shared_prefs/ordinary_reminder_alarm.xml",ET.tostring(root,encoding="unicode"))
    assert not posted(), "Recovery fixture started with existing notification"
    start()
    wait_for(posted,"actual notification posted from interrupted delivery outbox")
    wait_for(lambda: state().get("outbox.v1") is None and state().get("ledger.v1"),"outbox acknowledged and watermarks retained")
    wait_for(lambda: scheduler("precise",sentinel),"already delivered future occurrence suppressed after simulated rollback")
    # Kill/relaunch again; fixed ID and retained watermarks prevent scheduling
    # either consumed occurrence. No new notification may be created after stop.
    shell("am","force-stop",PKG)
    start()
    wait_for(lambda: scheduler("precise",sentinel),"watermarks survive process restart")
    assert not posted(), "Acknowledged batch replayed on restart"
    # Corrupt/truncated/missing store snapshots must not remove any marks.
    good=store_payload(lines)
    saved_marks=state()["ledger.v1"]
    for name,bad in (("truncated checksum",good[:-12]),("changed count",good.replace("count=3","count=0"))):
        shell("am","force-stop",PKG)
        write("files/organiser/entries.properties",bad)
        start()
        wait_for(lambda: state().get("error")=="true",name+" rejected")
        assert state().get("ledger.v1")==saved_marks,name+" pruned ledger"
        print("PASS "+name+" preserves ledger",flush=True)
    shell("am","force-stop",PKG)
    write("files/organiser/entries.properties","schema=1\ncount=0\n")
    start()
    assert state().get("ledger.v1")==saved_marks,"Unverified empty legacy store pruned ledger"
    print("PASS unverified empty legacy store preserves ledger",flush=True)
    shell("am","force-stop",PKG)
    write("files/organiser/entries.properties",good)
    start()
    wait_for(lambda: scheduler("precise",sentinel),"verified snapshot restores scheduling")
    # Simulate durable record deletion followed by process death before the
    # ledger cleanup. A fresh record with the same contents has a distinct UUID.
    shell("am","force-stop",PKG)
    fresh_id=str(uuid.uuid4())
    recreated_at=already_delivered
    assert recreated_at>epoch()+30,"Fixture expired before recreation"
    lines=["schema=1","count=2"]
    for i,(record_id,when,title) in enumerate(((fresh_id,recreated_at,"Recovery 1"),(ids[2],sentinel,"Remaining reminder"))):
        for k,v in {"id":record_id,"kind":"REMINDER","title":title,"body":"",
                    "when":local(when),"carrier":"","done":"false"}.items():
            lines.append(f"{i}.{k}={v}")
    write_store(lines)
    start()
    wait_for(lambda: scheduler("precise",recreated_at),"fresh UUID schedules after deletion")
    wait_for(lambda: state().get("ledger.v1")=="" and state().get("outbox.v1") is None,
             "deleted record watermarks durably pruned on reconciliation")
    assert not posted(),"Unexpected replay while pruning deleted records"
    print("PASS local reminder scheduling, delivery and recovery", flush=True)
finally:
    for filename, args in [
        ("alarm.txt", ("dumpsys", "alarm")),
        ("notification.txt", ("dumpsys", "notification")),
        ("logcat.txt", ("logcat", "-d", "-v", "threadtime")),
        ("deviceidle-after.txt", ("dumpsys", "deviceidle")),
    ]:
        try:
            (OUT / filename).write_text(shell(*args))
        except Exception as exc:
            print(f"Could not retain {filename}: {exc}", flush=True)
    for args in [("dumpsys", "deviceidle", "unforce"), ("dumpsys", "battery", "reset")]:
        try: shell(*args)
        except Exception: pass
    if deep_was_disabled:
        try: shell("dumpsys", "deviceidle", "disable", "deep")
        except Exception: pass
    try: adb("uninstall", PKG)
    except Exception: pass
