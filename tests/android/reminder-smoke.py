"""Real alarm smoke on a fresh disposable AOSP emulator. No physical-device use.
Fixtures are synthetic and installed with debug run-as, not a production API.
"""
import datetime as dt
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
    return subprocess.check_output(["adb", "-s", SERIAL, *args], input=data, text=True, timeout=timeout).strip()

def shell(*args):
    return adb("shell", *args)

def write(relative, data):
    # Paths below are fixed test paths, never derived from user input.
    adb("shell", "-T", f"run-as {PKG} sh -c 'cat > {relative}'", data=data)

def state():
    try:
        tree = ET.fromstring(shell("run-as", PKG, "cat", "shared_prefs/ordinary_reminder_alarm.xml"))
        return {e.attrib["name"]: e.attrib.get("value", e.text) for e in tree}
    except (subprocess.CalledProcessError, ET.ParseError):
        return {}

def wait_for(predicate, name, seconds=60):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        result = predicate()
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
    return any("NotificationRecord(" in line and re.search(r"pkg=org\.relay\.home\b.*?\bid=702\b", line) for line in dump.splitlines())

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
    write("files/organiser/entries.properties", "\n".join(lines) + "\n")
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
    shell("cmd", "deviceidle", "force-idle")
    wait_for(lambda: shell("cmd", "deviceidle", "get", "deep") == "IDLE", "deep Doze entered", 30)
    wait_for(posted, "actual local notification posted during Doze", 180)
    # Scheduler must skip the unselected daily event and advance to opted-in event.
    wait_for(lambda: scheduler("precise", recurring), "next opted-in recurring occurrence scheduled")
    old_token = int(state()["token"])
    shell("cmd", "deviceidle", "unforce")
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
    print("PASS local reminder scheduling, delivery and recovery", flush=True)
finally:
    for filename, args in [
        ("alarm.txt", ("dumpsys", "alarm")),
        ("notification.txt", ("dumpsys", "notification")),
        ("logcat.txt", ("logcat", "-d", "-v", "threadtime")),
    ]:
        try:
            (OUT / filename).write_text(shell(*args))
        except Exception as exc:
            print(f"Could not retain {filename}: {exc}", flush=True)
    for args in [("cmd", "deviceidle", "unforce"), ("dumpsys", "battery", "reset")]:
        try: shell(*args)
        except Exception: pass
    try: adb("uninstall", PKG)
    except Exception: pass
