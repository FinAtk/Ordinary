"""Shared host-side ADB/XML primitives. Caller owns timeout and UI policy."""
import subprocess

def adb_checked(serial, *args, timeout, data=None, capture_stderr=False, strip=False):
    kwargs = {"text": True, "timeout": timeout}
    if data is not None:
        kwargs["input"] = data
    if capture_stderr:
        kwargs["stderr"] = subprocess.STDOUT
    result = subprocess.check_output(["adb", "-s", serial, *args], **kwargs)
    return result.strip() if strip else result

def dump_xml(adb, device_path, evidence_path):
    adb("shell", "uiautomator", "dump", device_path)
    raw = adb("shell", "cat", device_path)
    evidence_path.write_text(raw)
    return raw
