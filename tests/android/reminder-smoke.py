"""Real alarm smoke on a fresh disposable AOSP emulator. No physical-device use.
Fixtures are synthetic and installed with debug run-as, not a production API.
"""
import os
import datetime as dt
import hashlib
import re
import subprocess
import time
import uuid
import xml.etree.ElementTree as ET
from pathlib import Path
from smoke_helpers import adb_checked, dump_xml
from reboot_observation import RebootObservation

PKG = "org.relay.home"
APK = "app/build/outputs/apk/debug/app-debug.apk"
OUT = Path("build/reminder-smoke")
OUT.mkdir(parents=True, exist_ok=True)
devices = subprocess.check_output(["adb", "devices"], text=True)
serials = re.findall(r"^(emulator-\d+)\s+device$", devices, re.M)
assert len(serials) == 1, "Exactly one running emulator required"
SERIAL = serials[0]

def adb(*args, data=None, timeout=60):
    return adb_checked(SERIAL, *args, timeout=timeout, data=data, capture_stderr=True, strip=True)

def shell(*args):
    return adb("shell", *args)

def write(relative, data):
    # Paths below are fixed test paths, never derived from user input.
    adb("shell", "-T", f"run-as {PKG} sh -c 'cat > {relative}'", data=data)

def replace_fixture_preferences(relative, data=None):
    # Only explicit synthetic replacements after force-stop. Real restart and
    # reboot checks must preserve Android's recovery files.
    assert relative in ("shared_prefs/relay.xml", "shared_prefs/ordinary_reminder_alarm.xml"), "Unexpected fixture preference path"
    shell("run-as", PKG, "rm", "-f", relative, relative + ".bak")
    if data is not None:
        write(relative, data)
        assert shell("run-as", PKG, "cat", relative) == data.strip(), "Fixture preference readback mismatch"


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
    replace_fixture_preferences("shared_prefs/relay.xml",
          '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>'
          '<map><boolean name="reminders.enabled" value="' + str(enabled).lower() + '" />'
          '<boolean name="reminders.precise" value="' + str(precise).lower() + '" />'
          '<set name="reminders.localEvents"><string>' + ids[3] + '</string></set></map>')
    # Clear only the test scheduler state, never real user data.
    replace_fixture_preferences("shared_prefs/ordinary_reminder_alarm.xml")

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
    observer = RebootObservation(SERIAL, api)
    with observer.phase("read-token"):
        old_token = int(state()["token"])
    with observer.phase("idle-unforce"):
        shell("dumpsys", "deviceidle", "unforce")
    with observer.phase("battery-reset"):
        shell("dumpsys", "battery", "reset")
    with observer.phase("reboot"):
        adb("reboot")
    with observer.phase("wait-for-device"):
        adb("wait-for-device", timeout=180)
    with observer.phase("boot-completed"):
        wait_for(lambda: shell("getprop", "sys.boot_completed") == "1", "reboot completed", 180)
    with observer.phase("wake-and-dismiss"):
        shell("input", "keyevent", "KEYCODE_WAKEUP")
        shell("wm", "dismiss-keyguard")
    # Do not start Ordinary: BOOT_COMPLETED must restore the future schedule.
    with observer.phase("receiver-restoration"):
        wait_for(lambda: scheduler("precise", recurring) and int(state()["token"]) > old_token,
                 "boot receiver restored future event", 120)
    with observer.phase("alarm-and-ledger"):
        wait_for(alarm_present, "alarm registered after reboot")
        assert not posted(), "Stale notification replayed after reboot"
        assert state().get("ledger.v1"), "Delivered occurrence watermark lost on reboot"
    observer.postboot()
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
    replace_fixture_preferences("shared_prefs/ordinary_reminder_alarm.xml",ET.tostring(root,encoding="unicode"))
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
    shell("run-as",PKG,"rm","-f","files/organiser/entries.properties")
    assert saved_marks and state().get("ledger.v1")==saved_marks,"Missing-store fixture lost planted ledger"
    start()
    wait_for(lambda: state().get("pending") is None,"missing organiser cancels pending schedule")
    assert state().get("ledger.v1")==saved_marks,"Missing store pruned ledger"
    shell("am","force-stop",PKG)
    start()
    assert state().get("ledger.v1")==saved_marks,"Missing store lost ledger after restart"
    print("PASS missing organiser preserves watermarks across restart",flush=True)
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
    # Exercise the actual editor and delete dialogs, not a direct call to the
    # policy helper. Preload only a synthetic saved draft to avoid keyboard/IME
    # variability; all confirmation and delete actions go through ordinary UI.
    shell("am","force-stop",PKG)
    current=epoch()
    original_id=str(uuid.uuid4())
    original_at, mark_at, edited_at=current+7200,current+3600,current+1800
    lines=["schema=1","count=1"]
    for k,v in {"id":original_id,"kind":"REMINDER","title":"Watermark original","body":"Original details",
                "when":local(original_at),"carrier":"","done":"false"}.items():
        lines.append("0."+k+"="+v)
    write_store(lines)
    root=ET.Element("map")
    for name in ("reminders.enabled","reminders.precise"):
        ET.SubElement(root,"boolean",name=name,value="true")
    for k,v in {"title":"Earlier copy","body":"Edited details","when":local(edited_at)}.items():
        ET.SubElement(root,"string",name="draft."+original_id+"."+k).text=v
    replace_fixture_preferences("shared_prefs/relay.xml",ET.tostring(root,encoding="unicode"))
    root=ET.Element("map")
    ET.SubElement(root,"string",name="ledger.v1").text=original_id+"|"+local(mark_at)
    ET.SubElement(root,"long",name="token",value="20000")
    replace_fixture_preferences("shared_prefs/ordinary_reminder_alarm.xml",ET.tostring(root,encoding="unicode"))
    start()
    wait_for(lambda: scheduler("precise",original_at),"original reminder scheduled before edit")
    def ui():
        raw=dump_xml(adb,"/sdcard/ordinary-reminder-ui.xml",OUT/"last-ui.xml")
        return ET.fromstring(raw)
    def ui_match(node,label):
        text=(node.get("text") or "").casefold()
        desc=(node.get("content-desc") or "").casefold()
        wanted=label.casefold()
        return node.get("package")==PKG and (text==wanted or desc==wanted or desc.startswith(wanted+", "))
    def ui_visible(label):
        return any(ui_match(n,label) for n in ui().iter("node"))
    def editor_value(label):
        return any(ui_match(n,label) and n.get("class")=="android.widget.EditText" for n in ui().iter("node"))
    def tap(label, scroll=False):
        for _ in range(12):
            tree=ui()
            parents={child:parent for parent in tree.iter() for child in parent}
            nodes=[]
            for n in tree.iter("node"):
                if not ui_match(n,label) or n.get("enabled")!="true":continue
                target=n
                while target is not None and target.get("clickable")!="true":target=parents.get(target)
                if target is not None and target.get("package")==PKG and target.get("enabled")=="true":nodes.append(target)
                elif n.get("resource-id")=="android:id/text1" and n.get("class")=="android.widget.TextView":
                    # Native AlertDialog list rows handle taps through ListView item listeners.
                    parent=parents.get(n)
                    if parent is not None and parent.get("resource-id")=="android:id/select_dialog_listview" and parent.get("package")==PKG and parent.get("enabled")=="true":
                        nodes.append(n)
            for n in nodes:
                bounds=list(map(int,re.findall(r"\d+",n.get("bounds",""))))
                if len(bounds)==4 and bounds[2]>bounds[0] and bounds[3]-bounds[1]>=24:
                    x1,y1,x2,y2=bounds
                    shell("input","tap",str((x1+x2)//2),str((y1+y2)//2))
                    time.sleep(.5)
                    return
            if scroll:
                sc=next((n for n in tree.iter("node") if n.get("class")=="android.widget.ScrollView" and n.get("scrollable")=="true"),None)
                if sc is not None:
                    x1,y1,x2,y2=map(int,re.findall(r"\d+",sc.get("bounds")))
                    x=(x1+x2)//2
                    shell("input","swipe",str(x),str(y2-(y2-y1)//5),str(x),str(y1+(y2-y1)//5),"350")
            time.sleep(.5)
        raise AssertionError("Could not tap UI action: "+label)
    def properties():
        raw=shell("run-as",PKG,"cat","files/organiser/entries.properties")
        return dict(line.split("=",1) for line in raw.splitlines() if line and not line.startswith("#") and "=" in line)
    tap("Organiser",scroll=True)
    tap("Reminders",scroll=True)
    tap("Watermark original",scroll=True)
    tap("Edit")
    wait_for(lambda: editor_value("Earlier copy"),"editor retains reviewed earlier draft")
    tap("Save")
    wait_for(lambda: ui_visible("Earlier alert already reserved"),"earlier-date confirmation shown")
    (OUT/"edit-confirmation.xml").write_text(ET.tostring(ui(),encoding="unicode"))
    tap("Keep editing")
    wait_for(lambda: editor_value("Earlier copy") and not ui_visible("Earlier alert already reserved"),"keep editing returns to draft")
    assert properties().get("count")=="1","Cancel unexpectedly changed record store"
    tap("Save")
    wait_for(lambda: ui_visible("Earlier alert already reserved"),"confirmation shown again")
    tap("Create new reminder")
    wait_for(lambda: properties().get("count")=="2","one-tap new reminder persisted")
    rows=properties()
    originals=[i for i in range(2) if rows.get(f"{i}.id")==original_id]
    copies=[i for i in range(2) if rows.get(f"{i}.title")=="Earlier copy"]
    assert len(originals)==len(copies)==1 and originals[0]!=copies[0],"Original or fresh reminder missing"
    oi,ci=originals[0],copies[0]
    assert rows[f"{oi}.when"].replace("\\:",":")==local(original_at),"Original date changed"
    assert rows[f"{ci}.when"].replace("\\:",":")==local(edited_at),"New reminder date not preserved"
    assert rows[f"{ci}.id"]!=original_id and rows[f"{ci}.kind"]=="REMINDER","Fresh UUID not assigned"
    assert rows[f"{ci}.body"]=="Edited details","Reviewed details lost"
    wait_for(lambda: scheduler("precise",edited_at),"new reminder schedules without old watermark")
    print("PASS original preserved and fresh UUID created through confirmation",flush=True)
    # Delete the original via UI, verifying the persisted mark is removed.
    start()
    tap("Organiser",scroll=True)
    tap("Reminders",scroll=True)
    tap("Watermark original",scroll=True)
    tap("Remove")
    wait_for(lambda: ui_visible("Remove Watermark original?"),"delete confirmation shown")
    tap("Remove")
    wait_for(lambda: properties().get("count")=="1","record deleted through UI")
    wait_for(lambda: state().get("ledger.v1")=="" and state().get("outbox.v1") is None,
             "UI deletion removes original watermark")
    wait_for(lambda: scheduler("precise",edited_at),"surviving reminder still scheduled")
    # A verified, committed empty store is distinct from legacy/missing/corrupt.
    tap("Earlier copy",scroll=True)
    tap("Remove")
    wait_for(lambda: ui_visible("Remove Earlier copy?"),"last-record deletion confirmation")
    tap("Remove")
    wait_for(lambda: properties().get("count")=="0","genuinely empty store written")
    empty=properties()
    assert empty.get("count")=="0" and state().get("ledger.v1")==""
    print("PASS verified empty store and no remaining ledger marks",flush=True)
    # Independently plant an orphan mark after the actual verified empty write.
    # A successful reconciliation must remove a nonempty ledger, not merely
    # observe the empty ledger left by earlier deletion.
    shell("am","force-stop",PKG)
    verified_empty=shell("run-as",PKG,"cat","files/organiser/entries.properties")
    assert "# ordinary-sha256=" in verified_empty and "count=0" in verified_empty,"Expected committed empty store"
    orphan=str(uuid.uuid4())+"|"+local(epoch()-60)
    root=ET.Element("map")
    ET.SubElement(root,"string",name="ledger.v1").text=orphan
    ET.SubElement(root,"long",name="token",value="30000")
    replace_fixture_preferences("shared_prefs/ordinary_reminder_alarm.xml",ET.tostring(root,encoding="unicode"))
    assert state().get("ledger.v1")==orphan,"Orphan fixture not persisted"
    print("PASS orphan watermark planted against committed empty store",flush=True)
    start()
    wait_for(lambda: state().get("ledger.v1")=="" and state().get("outbox.v1") is None,
             "verified empty snapshot prunes planted orphan watermark")
    assert not posted(),"Unexpected notification from empty store"
    shell("am","force-stop",PKG)
    start()
    assert state().get("ledger.v1")=="" and state().get("pending") is None,"Empty store cleanup not durable"
    print("PASS verified-empty orphan cleanup survives restart",flush=True)
    if os.environ.get("ORDINARY_INFORMATIONAL_DST")=="1":
        # DST draft preservation through the actual watermark warning dialog.
        # Test only on this disposable emulator; set a real zone, never the clock.
        # Derive the next gap and overlap from the host's IANA rules and confirm
        # the device zone and the app's own error/disabled button, not a simulated UI.
        from zoneinfo import ZoneInfo
        from dst_observation import DstObservation
        old_zone=shell("getprop","persist.sys.timezone")
        assert old_zone, "Original emulator timezone unavailable"
        old_auto=shell("settings","get","global","auto_time_zone")
        zone_id="America/New_York"
        zone=ZoneInfo(zone_id)
        try:
            shell("settings","put","global","auto_time_zone","0")
            shell("cmd","alarm","set-timezone",zone_id)
            wait_for(lambda: shell("getprop","persist.sys.timezone")==zone_id,"DST fixture timezone applied")
            now=dt.datetime.fromtimestamp(epoch(),zone).replace(tzinfo=None)
            candidates={}
            # Future dates only, avoid testing "past time" instead of DST.
            # On this IANA zone both transitions occur on Sunday in the early morning.
            for n in range(1,740):
                day=now.date()+dt.timedelta(days=n)
                if day.weekday()!=6: continue
                for hour in (1,2):
                    v=dt.datetime.combine(day,dt.time(hour,30))
                    valid=set()
                    for fold in (0,1):
                        aware=v.replace(tzinfo=zone,fold=fold)
                        utc=aware.astimezone(dt.timezone.utc)
                        if utc.astimezone(zone).replace(tzinfo=None)==v:
                            valid.add(utc)
                    if len(valid)==0 and "gap" not in candidates:candidates["gap"]=v
                    if len(valid)==2 and "overlap" not in candidates:candidates["overlap"]=v
                if len(candidates)==2:break
            assert set(candidates)=={"gap","overlap"},"Could not derive DST fixtures"
            for case in ("gap","overlap"):
                invalid=candidates[case]
                value=invalid.isoformat(timespec="seconds")
                record_id=str(uuid.uuid4())
                original=(invalid+dt.timedelta(days=3)).replace(hour=12,minute=0)
                mark=original-dt.timedelta(days=1)
                original_value=original.isoformat(timespec="seconds")
                original_title="DST original "+case
                draft_title="DST draft "+case
                draft_body="Keep these details "+case
                dst_obs=DstObservation(SERIAL,api,case,record_id,original_value,value,mark.isoformat(timespec="seconds"))
                shell("am","force-stop",PKG)
                dst_obs.checkpoint("after-force-stop")
                lines=["schema=1","count=1"]
                for k,v in {"id":record_id,"kind":"REMINDER","title":original_title,"body":"Original body",
                            "when":original_value,"carrier":"","done":"false"}.items():
                    lines.append("0."+k+"="+v)
                write_store(lines)
                before=shell("run-as",PKG,"cat","files/organiser/entries.properties")
                root=ET.Element("map")
                # No active reminder alerts in this isolated fixture; history still
                # drives the editor confirmation. Avoid scheduling synthetic alerts.
                for name in ("reminders.enabled","reminders.precise"):
                    ET.SubElement(root,"boolean",name=name,value="false")
                for k,v in {"title":draft_title,"body":draft_body,"when":value}.items():
                    ET.SubElement(root,"string",name="draft."+record_id+"."+k).text=v
                replace_fixture_preferences("shared_prefs/relay.xml",ET.tostring(root,encoding="unicode"))
                root=ET.Element("map")
                ET.SubElement(root,"string",name="ledger.v1").text=record_id+"|"+mark.isoformat(timespec="seconds")
                ET.SubElement(root,"long",name="token",value="40000")
                replace_fixture_preferences("shared_prefs/ordinary_reminder_alarm.xml",ET.tostring(root,encoding="unicode"))
                dst_obs.checkpoint("fixture-written")
                start()
                dst_obs.checkpoint("after-start")
                expected_mark=record_id+"|"+mark.isoformat(timespec="seconds")
                snapshot=state()
                assert snapshot.get("ledger.v1")==expected_mark, "DST fixture watermark did not survive startup"
                assert int(snapshot.get("token","-1"))>=40000, "DST fixture token regressed"
                assert shell("run-as",PKG,"cat","files/organiser/entries.properties")==before, "DST fixture store changed before editing"
                tap("Organiser",scroll=True)
                tap("Reminders",scroll=True)
                tap(original_title,scroll=True)
                tap("Edit")
                wait_for(lambda: editor_value(draft_title),"DST "+case+" draft opened")
                dst_obs.checkpoint("before-save")
                tap("Save")
                dst_obs.checkpoint("after-save-tap")
                with dst_obs.warning_result():
                    wait_for(lambda: ui_visible("Earlier alert already reserved"),"DST "+case+" warning opened")
                warning=ui()
                error_fragment=("does not exist because the clocks move forward" if case=="gap" else "occurs twice because the clocks move back")
                assert any(error_fragment in (n.get("text") or "") for n in warning.iter("node")), "Wrong DST explanation for "+case
                button=next((n for n in warning.iter("node") if ui_match(n,"Create new reminder")),None)
                assert button is not None and button.get("enabled")=="false","Invalid DST new-reminder action enabled"
                (OUT/("dst-"+case+"-warning.xml")).write_text(ET.tostring(warning,encoding="unicode"))
                tap("Keep editing")
                wait_for(lambda: editor_value(draft_title) and editor_value(draft_body) and editor_value(value)
                         and not ui_visible("Earlier alert already reserved"),"DST "+case+" draft retained after warning")
                (OUT/("dst-"+case+"-retained.xml")).write_text(ET.tostring(ui(),encoding="unicode"))
                assert shell("run-as",PKG,"cat","files/organiser/entries.properties")==before,"DST warning changed saved store"
                prefs=ET.fromstring(shell("run-as",PKG,"cat","shared_prefs/relay.xml"))
                values={e.attrib["name"]:e.text for e in prefs if e.tag=="string"}
                for k,v in {"title":draft_title,"body":draft_body,"when":value}.items():
                    assert values.get("draft."+record_id+"."+k)==v,"DST draft not durably retained: "+k
                tap("Keep draft")
                wait_for(lambda: ui_visible(original_title) and not editor_value(draft_title),"DST "+case+" editor closed with draft")
                tap(original_title,scroll=True)
                tap("Edit")
                wait_for(lambda: editor_value(draft_title) and editor_value(draft_body) and editor_value(value),"DST "+case+" draft reopened unchanged")
                assert shell("run-as",PKG,"cat","files/organiser/entries.properties")==before,"DST reopen changed store"
                (OUT/("dst-"+case+"-reopened.xml")).write_text(ET.tostring(ui(),encoding="unicode"))
                print("PASS DST "+case+" disabled action, warning return, durable draft and unchanged store",flush=True)
        finally:
            shell("am","force-stop",PKG)
            shell("cmd","alarm","set-timezone",old_zone)
            if old_auto=="null":shell("settings","delete","global","auto_time_zone")
            else:shell("settings","put","global","auto_time_zone",old_auto)
            assert shell("getprop","persist.sys.timezone")==old_zone,"Could not restore emulator timezone"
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
