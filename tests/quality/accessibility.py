"""Selected visible touch targets and large-font navigation, not full accessibility certification."""
import re, subprocess, time, json, xml.etree.ElementTree as ET
from pathlib import Path
PKG="org.relay.home"
OUT=Path("build/accessibility");OUT.mkdir(parents=True,exist_ok=True)
devices=re.findall(r"^(emulator-\d+)\s+device$",subprocess.check_output(["adb","devices"],text=True),re.M)
assert len(devices)==1
def adb(*args):return subprocess.check_output(["adb","-s",devices[0],*args],text=True,timeout=60).strip()
def sh(*args):return adb("shell",*args)
def xml():
    sh("uiautomator","dump","/sdcard/ordinary-a11y.xml")
    return sh("cat","/sdcard/ordinary-a11y.xml")
def bounds(n):
    b=list(map(int,re.findall(r"\d+",n.get("bounds",""))))
    assert len(b)==4 and b[2]>b[0] and b[3]>b[1],"invalid bounds"
    return b
density=sh("wm","density")
dpi=int(re.findall(r"(?:Physical|Override) density: (\d+)",density)[-1])
scale=dpi/160
results=[]; failures=[]
def find(label,field=False):
    # Search each viewport. Require actual accessible action, not decorative text.
    for direction in (1,-1,1):
        for _ in range(10):
            raw=xml();root=ET.fromstring(raw)
            nodes=[n for n in root.iter("node") if n.get("package")==PKG and n.get("enabled")=="true"]
            if field:
                labels=[n for n in nodes if n.get("class")=="android.widget.TextView" and n.get("text")==label]
                fields=[n for n in nodes if n.get("class")=="android.widget.EditText"]
                if len(labels)==1 and len(fields)==1:return fields[0],raw
            else:
                matches=[n for n in nodes if n.get("clickable")=="true" and ((n.get("content-desc") or "").split(", ",1)[0]==label or n.get("text")==label)]
                if len(matches)==1:
                    n=matches[0];b=bounds(n)
                    if b[3]-b[1]>=48*scale:return n,raw
                    # A clipped control at the edge of a scroll view may be visible
                    # only partially. If fully inside it, measure without skipping.
                    sc=next((x for x in nodes if x.get("scrollable")=="true" and x.get("class")=="android.widget.ScrollView"),None)
                    if sc is None:return n,raw
                    v=bounds(sc)
                    if b[1]>v[1]+1 and b[3]<v[3]-1:return n,raw
            sc=next((x for x in nodes if x.get("scrollable")=="true" and x.get("class")=="android.widget.ScrollView"),None)
            if sc is None:break
            x1,y1,x2,y2=bounds(sc);x=(x1+x2)//2
            a=y1+(y2-y1)//5;b=y2-(y2-y1)//5
            sh("input","swipe",str(x),str(b if direction==1 else a),str(a if direction==1 else b),"350")
            time.sleep(.2)
    raise AssertionError("No fully inspectable target: "+label)
def check(screen,label,tap=False,field=False):
    n,raw=find(label,field);b=bounds(n)
    width=(b[2]-b[0])/scale;height=(b[3]-b[1])/scale
    name=n.get("content-desc") or ""
    okay=width>=48 and height>=48 and (field or bool(name.strip()))
    row={"font":font,"screen":screen,"label":label,"width_dp":width,"height_dp":height,"description":name,"separate_field_label":field,"pass":okay}
    results.append(row);print(json.dumps(row),flush=True)
    (OUT/f"{len(results):03d}.xml").write_text(raw)
    if not okay:failures.append(row)
    if tap:sh("input","tap",str((b[0]+b[2])//2),str((b[1]+b[3])//2))
def home():
    assert "Status: ok" in sh("am","start","-W","-n",PKG+"/.HomeActivity","-a","android.intent.action.MAIN")
assert not sh("pm","list","packages",PKG),"Fresh emulator required"
old=sh("settings","get","system","font_scale")
try:
    assert "Success" in adb("install","app/build/outputs/apk/debug/app-debug.apk")
    for font in ("1.0","1.5"):
        sh("settings","put","system","font_scale",font)
        assert abs(float(sh("settings","get","system","font_scale"))-float(font))<.01
        sh("am","force-stop",PKG);home()
        for label in ("Phone","Messages","Organiser","Tools"):check("Home",label)
        home();check("Home","Phone",tap=True)
        for label in ("Dial a number","Browse device contacts","Open phone app"):check("Phone",label)
        check("Phone","Dial a number",tap=True)
        check("Dial","Phone number",field=True)
        check("Dial","Open native dialler")
        sh("input","keyevent","KEYCODE_BACK");check("Phone","Dial a number")
        home();check("Home","Organiser",tap=True)
        for label in ("Notes","Calendar","Reminders"):check("Organiser",label)
        check("Organiser","Reminders",tap=True)
        for label in ("Reminder alerts","New reminder"):check("Reminders",label)
        home();check("Home","Find",tap=True);check("Find","Find saved information",field=True)
        home();check("Home","Phone")
finally:
    (OUT/"results.json").write_text(json.dumps({"density_dpi":dpi,"targets":results,"failures":failures},indent=2))
    if old=="null":sh("settings","delete","system","font_scale")
    else:sh("settings","put","system","font_scale",old)
assert not failures,"Selected targets failed 48dp or accessible-description check: "+str(failures)
print("PASS selected targets and navigation at normal and 1.5 font scale; not TalkBack or full-screen coverage")
