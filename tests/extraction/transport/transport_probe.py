"""CI emulator ONLY. Four fixed synthetic packages; no real application or user data."""
import json
import os
from pathlib import Path
import re
import subprocess
import time
import uuid

OUT = Path("build/extraction-transport")
PKGS = {k: "org.ordinary.extraction."+k for k in ("control","excluded","rootonly","externalonly")}
DOMAINS = {"root","file","database","sharedpref","external",
           "device_root","device_file","device_database","device_sharedpref"}
LOCAL = "com.android.localtransport/.LocalTransport"

def require(ok, message):
    if not ok:
        raise RuntimeError(message)

def check_values(values, expected):
    require(isinstance(values,dict) and set(values)==DOMAINS, "missing or unknown storage domain")
    target = dict.fromkeys(DOMAINS,expected) if isinstance(expected,str) else expected
    require(isinstance(target,dict) and set(target)==DOMAINS and
            all(value in ("match","absent") for value in target.values()), "invalid expectation")
    require(values==target,"unexpected sentinel states, expected "+json.dumps(target,sort_keys=True)+": "+json.dumps(values,sort_keys=True))

def restore_expectation(kind):
    require(kind in PKGS,"unknown fixture")
    if kind=="control":
        return dict.fromkeys(DOMAINS,"match")
    permitted={"rootonly":"root","externalonly":"external"}.get(kind)
    return {d:"match" if d==permitted else "absent" for d in DOMAINS}

def restore_token(text):
    tokens = re.findall(r"(?m)^\s*([0-9a-fA-F]+)\s*:\s*.+$",text)
    require(len(tokens)==1 and int(tokens[0],16)!=0,"no unique nonzero local restore set")
    return tokens[0]

def backup_success(text,pkg):
    lines = text.splitlines()
    require(lines.count(f"Package {pkg} with result: Success")==1 and
            lines.count("Backup finished with result: Success")==1 and
            len([line for line in lines if line.startswith(f"Package {pkg} with result: ")])==1,
            "backup refused/failed or not demonstrably successful: "+pkg)

def selected(text):
    return [line.strip().removeprefix("*").strip() for line in text.splitlines()
            if line.strip().startswith("*")]

def available(text):
    return {line.strip().removeprefix("*").strip() for line in text.splitlines()
            if line.strip().removeprefix("*").strip()==LOCAL}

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
    # Backup service/transport registration may lag boot completion. Poll only
    # read-only readiness before selecting the exact local component once.
    shell("pm","path","com.android.localtransport",allow_failure=True)
    shell("getprop","sys.boot_completed")
    deadline=time.monotonic()+60
    while True:
        listing=shell("bmgr","list","transports",timeout=15)
        if available(listing)=={LOCAL}:
            break
        if time.monotonic()>=deadline:
            shell("dumpsys","backup",allow_failure=True)
            raise RuntimeError("NOT REACHED: local transport unavailable after bounded readiness check")
        time.sleep(2)
    shell("bmgr","transport",LOCAL)
    require(selected(shell("bmgr","list","transports"))==[LOCAL],"local transport not selected")
    shell("settings","put","secure","backup_local_transport_parameters","is_encrypted=true")
    shell("bmgr","enable","true")
    shell("bmgr","autorestore","false")
    require(re.search(r"(?im)^backup manager currently enabled\s*$",shell("bmgr","enabled")) is not None,"backup not demonstrably enabled")
    nonces={k:uuid.uuid4().hex for k in PKGS}
    def inspect(kind,operation,expected):
        pkg=PKGS[kind]
        request=uuid.uuid4().hex
        # The fixture immediately finishes; waiting for a displayed activity
        # is unrelated to proof of a fresh completed synthetic request.
        launch=shell("am","start","-n",pkg+"/org.ordinary.extraction.fixture.Probe",
                     "--es","request",request,"--es","nonce",nonces[kind],"--es","operation",operation)
        require("Starting: Intent" in launch and not re.search(r"(?im)^(error|exception):",launch),"fixture launch failed")
        deadline=time.monotonic()+30
        while time.monotonic()<deadline:
            raw,rc=adb("shell","run-as",pkg,"cat","no_backup/probe-result.json",allow_failure=True)
            if rc==0:
                data=json.loads(raw)
                if data.get("request")==request:
                    require("error" not in data,"fixture error: "+str(data.get("error")))
                    check_values(data.get("values"),expected)
                    print(f"PASS {kind} {operation}: {json.dumps(data['values'],sort_keys=True)}",flush=True)
                    return
            time.sleep(0.5)
        raise RuntimeError("fresh fixture result not observed")
    try:
        for kind,pkg in PKGS.items():
            require("Success" in adb("install","-t",str(OUT/(kind+".apk")))[0],"fixture install failed")
            inspect(kind,"inspect","absent")
            inspect(kind,"seed","match")
            inspect(kind,"inspect","match")
        # Metadata and each positive payload must be demonstrably successful.
        backup_success(shell("bmgr","backupnow","@pm@",timeout=180),"@pm@")
        outcomes={}
        for kind in ("control","rootonly","externalonly","excluded"):
            pkg=PKGS[kind]
            require(selected(shell("bmgr","list","transports"))==[LOCAL],"transport changed")
            result=shell("bmgr","backupnow",pkg,timeout=180)
            if kind=="excluded" and (
                    f"Package {pkg} with result: Transport rejected package because it wasn't able to process it at the time" in result.splitlines()
                    and "Backup finished with result: Success" in result.splitlines()):
                # Exact all-exclude test is still inconclusive, NOT a success.
                outcomes[kind]="NOT_PROVEN_TRANSPORT_REJECTED"
                print("NOT PROVEN exact all-exclusion backup: transport rejected package",flush=True)
                continue
            backup_success(result,pkg)
            outcomes[kind]="BACKUP_SUCCESS"
        token=restore_token(shell("bmgr","list","sets"))
        for kind in ("control","rootonly","externalonly","excluded"):
            pkg=PKGS[kind]
            if outcomes[kind]!="BACKUP_SUCCESS":
                continue
            # Destructive only to the four fresh synthetic fixture packages.
            require(shell("pm","clear","--user","0",pkg)=="Success","fixture clear failed")
            inspect(kind,"inspect","absent")
            require(selected(shell("bmgr","list","transports"))==[LOCAL],"transport changed")
            restored=shell("bmgr","restore",token,pkg,timeout=180)
            require(re.search(r"(?im)restoreFinished:\s*0\b",restored) is not None,
                    "restore refused or not demonstrably successful: "+pkg)
            inspect(kind,"inspect",restore_expectation(kind))
            outcomes[kind]="RESTORE_VERIFIED"
        require(all(outcomes[k]=="RESTORE_VERIFIED" for k in ("control","rootonly","externalonly")),
                "positive control and complementary fixtures must all restore")
        print("PASS DIFFERENTIAL LOCAL TRANSPORT: control all nine, rootonly root, externalonly external; all nine exclusion domains covered across separate fixtures",flush=True)
        exact=outcomes["excluded"]=="RESTORE_VERIFIED"
        (OUT/"result.json").write_text(json.dumps({"api":api,"transport":LOCAL,
            "status":"PASS_LOCAL_TRANSPORT_FIXTURES_ONLY" if exact else "PARTIAL_DIFFERENTIAL_ONLY",
            "outcomes":outcomes,"domains":sorted(DOMAINS),
            "limits":"Differential variants are not simultaneous exact-rule proof; not actual Ordinary upgrade, platform D2D, OEM/cloud guarantee or physical-device evidence."},indent=2)+"\n")
        require(exact,"exact all-exclusion fixture remains unproven; differential evidence retained")
    finally:
        adb("logcat","-d","-v","threadtime",timeout=60,allow_failure=True)
        shell("dumpsys","backup",allow_failure=True)
        # Emulator is destroyed by CI; no device-wide cleanup or transport wipe.

if __name__=="__main__":
    main()
