"""CI emulator ONLY. Two fixed synthetic packages; no real application or user data."""
import json
import os
from pathlib import Path
import re
import subprocess
import time
import uuid

OUT = Path("build/extraction-transport")
PKGS = {k: "org.ordinary.extraction."+k for k in ("control","excluded")}
DOMAINS = {"root","file","database","sharedpref","external",
           "device_root","device_file","device_database","device_sharedpref"}
LOCAL = "com.android.localtransport/.LocalTransport"

def require(ok, message):
    if not ok:
        raise RuntimeError(message)

def check_values(values, expected):
    require(isinstance(values,dict) and set(values)==DOMAINS, "missing or unknown storage domain")
    require(all(value==expected for value in values.values()),
            "unexpected sentinel states, expected "+expected+": "+json.dumps(values,sort_keys=True))

def restore_token(text):
    tokens = re.findall(r"(?m)^\s*([0-9a-fA-F]+)\s*:\s*.+$",text)
    require(len(tokens)==1 and int(tokens[0],16)!=0,"no unique nonzero local restore set")
    return tokens[0]

def backup_success(text,pkg):
    require(f"Package {pkg} with result: Success" in text and
            "Backup finished with result: Success" in text,
            "backup refused/failed or not demonstrably successful: "+pkg)

def selected(text):
    return [line.strip().removeprefix("*").strip() for line in text.splitlines()
            if line.strip().startswith("*")]

def main():
    require(os.environ.get("GITHUB_ACTIONS")=="true" and
            os.environ.get("ORDINARY_DISPOSABLE_EXTRACTION")=="1",
            "only the dedicated disposable CI workflow may run this test")
    devices=subprocess.check_output(["adb","devices"],text=True,timeout=30)
    connected=[line.split() for line in devices.splitlines()[1:] if line.strip()]
    require(len(connected)==1 and len(connected[0])==2 and
            re.fullmatch(r"emulator-\d+",connected[0][0]) and connected[0][1]=="device",
            "one online emulator required; refusing real devices")
    serial=connected[0][0]
    log=OUT/"transport.log"
    def adb(*args,timeout=60,allow_failure=False):
        cp=subprocess.run(["adb","-s",serial,*args],text=True,capture_output=True,timeout=timeout)
        with log.open("a") as f:
            f.write("$ "+" ".join(args)+"\n"+cp.stdout+cp.stderr+"\nexit="+str(cp.returncode)+"\n")
        if not allow_failure:
            require(cp.returncode==0,"ADB failed: "+" ".join(args))
        return cp.stdout.strip(),cp.returncode
    def shell(*args,**kwargs):
        return adb("shell",*args,**kwargs)[0]
    require(shell("getprop","ro.kernel.qemu")=="1" or shell("getprop","ro.boot.qemu")=="1",
            "not a confirmed emulator")
    api=shell("getprop","ro.build.version.sdk")
    require(api in ("29","35") and api==os.environ.get("EXPECTED_API"),"incorrect API")
    require(shell("am","get-current-user")=="0","unexpected Android user")
    shell("getprop","ro.build.fingerprint")
    for pkg in PKGS.values():
        require("package:" not in shell("pm","path",pkg,allow_failure=True),
                "fixture already present; use fresh emulator")
    # Only the AOSP local transport. No account, network backup, or device wipe.
    shell("bmgr","list","transports")
    shell("bmgr","transport",LOCAL)
    require(selected(shell("bmgr","list","transports"))==[LOCAL],"local transport not selected")
    shell("settings","put","secure","backup_local_transport_parameters","is_encrypted=true")
    shell("bmgr","enable","true")
    shell("bmgr","autorestore","false")
    require("enabled" in shell("bmgr","enabled").lower(),"backup not enabled")
    nonces={k:uuid.uuid4().hex for k in PKGS}
    def inspect(kind,operation,expected):
        pkg=PKGS[kind]
        request=uuid.uuid4().hex
        launch=shell("am","start","-W","-n",pkg+"/org.ordinary.extraction.fixture.Probe",
                     "--es","request",request,"--es","nonce",nonces[kind],"--es","operation",operation)
        require("Status: ok" in launch,"fixture launch failed")
        deadline=time.monotonic()+30
        while time.monotonic()<deadline:
            raw,rc=adb("shell","run-as",pkg,"cat","no_backup/probe-result.json",allow_failure=True)
            if rc==0:
                data=json.loads(raw)
                if data.get("request")==request:
                    require("error" not in data,"fixture error: "+str(data.get("error")))
                    check_values(data.get("values"),expected)
                    print(f"PASS {kind} {operation}: all nine domains {expected}",flush=True)
                    return
            time.sleep(0.5)
        raise RuntimeError("fresh fixture result not observed")
    try:
        for kind,pkg in PKGS.items():
            require("Success" in adb("install","-t",str(OUT/(kind+".apk")))[0],"fixture install failed")
            inspect(kind,"inspect","absent")
            inspect(kind,"seed","match")
            inspect(kind,"inspect","match")
        # Package-manager metadata must be backed up before full backup.
        meta=shell("bmgr","backupnow","@pm@",timeout=180)
        backup_success(meta,"@pm@")
        for kind,pkg in PKGS.items():
            require(selected(shell("bmgr","list","transports"))==[LOCAL],"transport changed")
            backup_success(shell("bmgr","backupnow",pkg,timeout=180),pkg)
        token=restore_token(shell("bmgr","list","sets"))
        for kind,pkg in PKGS.items():
            # Destructive only to the two newly installed synthetic fixture packages.
            require(shell("pm","clear","--user","0",pkg)=="Success","fixture clear failed")
            inspect(kind,"inspect","absent")
            require(selected(shell("bmgr","list","transports"))==[LOCAL],"transport changed")
            restored=shell("bmgr","restore",token,pkg,timeout=180)
            require(re.search(r"(?im)restoreFinished:\s*0\b",restored) is not None,
                    "restore refused or not demonstrably successful: "+pkg)
            inspect(kind,"inspect","match" if kind=="control" else "absent")
        print("PASS LOCAL TRANSPORT: positive control restored all nine domains; eligible exclusion fixture restored none",flush=True)
        (OUT/"result.json").write_text(json.dumps({"api":api,"transport":LOCAL,
            "status":"PASS_LOCAL_TRANSPORT_FIXTURES_ONLY","domains":sorted(DOMAINS),
            "limits":"Not actual Ordinary upgrade, platform D2D, OEM/cloud guarantee or physical-device evidence."},indent=2)+"\n")
    finally:
        adb("logcat","-d","-v","threadtime",timeout=60,allow_failure=True)
        shell("dumpsys","backup",allow_failure=True)
        # Emulator is destroyed by CI; no device-wide cleanup or transport wipe.

if __name__=="__main__":
    main()
