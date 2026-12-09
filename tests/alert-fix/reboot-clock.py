"""Required real reboot/clock-change regression on disposable AOSP only.

First boot uses an already-due persisted registration fixture, not a timed
power-off crossing; the separate timed crossing diagnostic remains deferred.
No production hooks, no force-stop, no launch of HomeActivity after seeding.
"""
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PKG = "org.relay.home"
OUT = Path("build/alert-fix")
devices = subprocess.check_output(["adb", "devices"], text=True)
serials = re.findall(r"^(emulator-\d+)\s+device$", devices, re.M)
assert len(serials) == 1, "Exactly one disposable emulator required"
SERIAL = serials[0]
def adb(*args, timeout=60):
    return subprocess.check_output(["adb", "-s", SERIAL, *args], text=True,
                                   stderr=subprocess.STDOUT, timeout=timeout).strip()
def sh(*args):
    return adb("shell", *args)
def wait(pred, label, seconds=120):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        try:
            if pred():
                return
        except (subprocess.CalledProcessError, ET.ParseError):
            pass
        time.sleep(1)
    raise AssertionError("NOT REACHED: " + label)
def state():
    tree = ET.fromstring(sh("run-as", PKG, "cat", "shared_prefs/ordinary_reminder_alarm.xml"))
    return {e.attrib["name"]: e.attrib.get("value", e.text or "") for e in tree}
def epoch():
    return int(sh("date", "+%s")) * 1000
def instrument(scenario):
    result = sh("am", "instrument", "-w", "-r", "-e", "scenario", scenario, "org.relay.test/.DueAlertProbe")
    (OUT / (scenario + "-last.txt")).write_text(result)
    assert "INSTRUMENTATION_CODE: -1" in result and "HARNESS/INFRASTRUCTURE" not in result, result
    return result
def notice():
    out = instrument("inspect")
    match = re.search(r"^NOTICE (NONE|[0-9a-f-]{36} \d+)$", out, re.M)
    assert match, out
    return match.group(1)
def reboot(label):
    old = sh("cat", "/proc/sys/kernel/random/boot_id")
    adb("reboot", timeout=180)
    adb("wait-for-device", timeout=180)
    wait(lambda: sh("getprop", "sys.boot_completed") == "1" and
         sh("cat", "/proc/sys/kernel/random/boot_id") != old, label, 180)
    sh("input", "keyevent", "KEYCODE_WAKEUP")
    sh("wm", "dismiss-keyguard")
def save(label):
    for n, args in [("alarm", ("dumpsys","alarm")), ("notice", ("dumpsys","notification")),
                    ("package", ("dumpsys","package",PKG))]:
        (OUT / (label+"-"+n+".txt")).write_text(sh(*args))
    (OUT / (label+"-state.txt")).write_text(repr(state()))
def settled(old_token, later):
    s = state()
    return int(s.get("token","0")) > old_token and s.get("pending") == str(later) and \
           "org.relay.home.REMINDER_FIRE" in sh("dumpsys","alarm")
def set_clock(value):
    sh("cmd","alarm","set-time",str(value))
    wait(lambda: abs(epoch()-value)<8000, "actual guest clock change", 15)

assert int(sh("getprop","ro.build.version.sdk")) in (29,35)
seed = instrument("seed-reboot")
m = re.search(r"^REBOOT_FIXTURE ([0-9a-f-]{36}) (\d+) (\d+) (\d+) (\S+)$", seed, re.M)
assert m, seed
due_id, at, later, token, local = m.groups()
at,later,token = map(int,(at,later,token))
assert state().get("pending")==str(at) and not state().get("ledger.v1") and not state().get("outbox.v1")
assert re.search(r"User 0:.*\bstopped=false\b",sh("dumpsys","package",PKG)), "package stopped before reboot"
assert epoch() >= at
save("before-boot")
reboot("first actual reboot")
wait(lambda: settled(token,later), "first boot receiver registered future sentinel")
first = state()
mark = first.get("ledger.v1","")
assert mark == due_id+"|"+local and not first.get("outbox.v1") and first.get("error")!="true", first
first_notice = notice()
assert first_notice != "NONE", "LOSS: no notification after first real reboot"
save("first-boot")
# Actual clock rollback, then recross the due instant. Require real receiver
# reconciliation and an identical active batch and post time, not merely a fixed ID.
original_auto = sh("settings","get","global","auto_time")
wall0, mono0 = epoch(), time.monotonic()
try:
    sh("settings","put","global","auto_time","0")
    old_token = int(state()["token"])
    set_clock(at-120000)
    assert epoch()<at, "rollback not before due instant"
    wait(lambda: settled(old_token,later), "clock rollback receiver reconciled")
    assert state().get("ledger.v1")==mark and not state().get("outbox.v1")
    assert notice()==first_notice, "duplicate or lost notification after rollback"
    old_token = int(state()["token"])
    set_clock(wall0+int((time.monotonic()-mono0)*1000))
    assert epoch()>at, "clock did not recross due instant"
    wait(lambda: settled(old_token,later), "forward clock receiver reconciled")
    assert state().get("ledger.v1")==mark and not state().get("outbox.v1")
    assert notice()==first_notice, "duplicate or lost notification after recross"
    save("clock-rollback")
    print("PASS CASE exactly once: actual clock rollback and recross",flush=True)
finally:
    set_clock(wall0+int((time.monotonic()-mono0)*1000))
    if original_auto=="null":sh("settings","delete","global","auto_time")
    else:sh("settings","put","global","auto_time",original_auto)
old_token=int(state()["token"])
reboot("second actual reboot")
wait(lambda: settled(old_token,later), "second boot receiver registered future sentinel")
assert state().get("ledger.v1")==mark and not state().get("outbox.v1") and state().get("error")!="true"
second_notice=notice()
assert second_notice in ("NONE",first_notice), "notification replayed after second reboot"
# AOSP normally clears notifications on reboot; if preserved, the original
# batch and post time must be identical. Observe twice after reconciliation.
time.sleep(5)
assert notice() in ("NONE",first_notice), "late notification replay after second reboot"
save("second-boot")
print("PASS CASE exactly once: two actual reboots",flush=True)
