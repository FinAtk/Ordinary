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

def validate_payload_path(path, roots):
    allowed={f"{root}/{domain}/{pkg}" for root in roots
             for domain in ("_full","_delta") for pkg in PKGS.values()}
    require(path in allowed, "unapproved transport path")

def verify_payload_sizes(full, delta, expected):
    require(isinstance(full, int) and full >= 0 and isinstance(delta, int) and delta >= 0,
            "invalid payload inspection")
    if expected:
        require(full > 0 and delta == 0, "positive full-backup control missing or unexpected key/value data")
    else:
        require(full == 0 and delta == 0, "excluded package has stored payload bytes")

def rejection(text,pkg):
    lines=text.splitlines()
    exact=f"Package {pkg} with result: Transport rejected package because it wasn't able to process it at the time"
    return (lines.count(exact)==1 and lines.count("Backup finished with result: Success")==1 and
            len([line for line in lines if line.startswith(f"Package {pkg} with result: ")])==1)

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
    # Root is used solely to read the disposable emulator's local transport
    # archive; no root operation is performed on a user's device.
    adb("root",timeout=30)
    adb("wait-for-device",timeout=60)
    require(shell("id","-u")=="0","NOT REACHED: root transport archive inspection unavailable")
    require(shell("getprop","ro.kernel.qemu")=="1" or shell("getprop","ro.boot.qemu")=="1",
            "emulator identity changed after adb root")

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
            if kind=="excluded" and rejection(result,pkg):
                outcomes[kind]="TRANSPORT_REJECTED_PENDING_PAYLOAD_PROOF"
                print("EXACT exclusion rejected; require direct payload absence and restore inspection",flush=True)
                continue
            backup_success(result,pkg)
            outcomes[kind]="BACKUP_SUCCESS"
        token=restore_token(shell("bmgr","list","sets"))
        # The selected local transport's active set is resolved by the positive
        # control, never by an empty search or unchecked directory assumption.
        # Android's legacy transport uses /cache/backup; later builds use its
        # private files directory. Inspect only these allowlisted emulator paths.
        roots=[f"/data/user/0/com.android.localtransport/files/{int(token,16)}",
               f"/data/user_de/0/com.android.localtransport/files/{int(token,16)}",
               f"/cache/backup/{int(token,16)}"]
        def size(path):
            validate_payload_path(path,roots)
            raw=shell("sh","-c",f"'if [ -f {path} ]; then stat -c %s {path}; elif [ -e {path} ]; then exit 3; else echo 0; fi'")
            require(re.fullmatch(r"[0-9]+",raw) is not None,"invalid full payload stat")
            return int(raw)
        def delta_count(root,pkg):
            path=f"{root}/_delta/{pkg}"
            validate_payload_path(path,roots)
            raw=shell("sh","-c",f"'if [ -d {path} ]; then find {path} -type f; elif [ -e {path} ]; then exit 3; fi'")
            entries=raw.splitlines() if raw else []
            require(all(x.startswith(path+"/") for x in entries),"invalid delta inspection")
            return len(entries)
        candidates=[root for root in roots if size(root+"/_full/"+PKGS["control"])>0]
        require(len(candidates)==1,"NOT REACHED: positive control not uniquely located in local transport archive")
        root=candidates[0]
        require(adb("shell","test","-d",root+"/_full",allow_failure=True)[1]==0 and
                adb("shell","test","-d",root+"/_delta",allow_failure=True)[1]==0,
                "local transport archive directories unavailable")
        evidence={}
        for kind,pkg in PKGS.items():
            full=size(root+"/_full/"+pkg)
            delta=delta_count(root,pkg)
            verify_payload_sizes(full,delta,kind!="excluded")
            evidence[kind]={"full_bytes":full,"delta_files":delta}
        # Reject payloads under alternative supported paths as well.
        for other in roots:
            if other!=root:
                verify_payload_sizes(size(other+"/_full/"+PKGS["excluded"]),delta_count(other,PKGS["excluded"]),False)
        (OUT/"payload-evidence.json").write_text(json.dumps({"root":root,"token":token,"packages":evidence},indent=2)+"\n")
        print("PASS EXACT PAYLOAD ABSENCE: control and both differential payloads present; excluded full bytes and delta files zero",flush=True)

        for kind in ("control","rootonly","externalonly","excluded"):
            pkg=PKGS[kind]
            require(outcomes[kind] in ("BACKUP_SUCCESS","TRANSPORT_REJECTED_PENDING_PAYLOAD_PROOF"),"unverified backup result")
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
        exact=outcomes["excluded"]=="RESTORE_VERIFIED" and evidence["excluded"]=={"full_bytes":0,"delta_files":0}
        (OUT/"result.json").write_text(json.dumps({"api":api,"transport":LOCAL,
            "status":"PASS_LOCAL_TRANSPORT_FIXTURES_ONLY" if exact else "PARTIAL_DIFFERENTIAL_ONLY",
            "outcomes":outcomes,"domains":sorted(DOMAINS),
            "limits":"Exact synthetic fixture uses the same local transport and backup mechanism as controls; not actual Ordinary upgrade, platform D2D, OEM/cloud guarantee or physical-device evidence."},indent=2)+"\n")
        require(exact,"exact all-exclusion fixture remains unproven; differential evidence retained")
    finally:
        adb("logcat","-d","-v","threadtime",timeout=60,allow_failure=True)
        shell("dumpsys","backup",allow_failure=True)
        # Emulator is destroyed by CI; no device-wide cleanup or transport wipe.

if __name__=="__main__":
    main()
