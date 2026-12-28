"""Exercise actual favorite buttons, persisted selection, and recycled icon colors."""
import json, os, pathlib, re, subprocess, time, xml.etree.ElementTree as ET
from PIL import Image

A=pathlib.Path("artifacts"); A.mkdir(exist_ok=True)
P="io.github.bexonpak.regions"; ACT=P+"/.feature.regions.MainActivity"
RESULT={"before_sha":os.environ["BEFORE_SHA"],"after_sha":os.environ["AFTER_SHA"]}
def save(**kw):
    RESULT.update(kw); (A/"result.json").write_text(json.dumps(RESULT,indent=2))
def adb(*args, check=True, timeout=55):
    return subprocess.run(["adb",*args],check=check,timeout=timeout,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True).stdout.strip()
def dump():
    adb("shell","uiautomator","dump","/sdcard/regions-favorites.xml")
    return ET.fromstring(adb("shell","cat","/sdcard/regions-favorites.xml"))
def bounds(n):
    return tuple(map(int,re.findall(r"\d+",n.get("bounds",""))))
def point(n):
    x,y,X,Y=bounds(n);return ((x+X)//2,(y+Y)//2)
def tap(n):
    x,y=point(n);adb("shell","input","tap",str(x),str(y))
def wait(regex,timeout=30,fields=("text","content-desc")):
    pattern=re.compile(regex,re.I);end=time.monotonic()+timeout
    while time.monotonic()<end:
        try:
            for n in dump().iter("node"):
                if any(pattern.search(n.get(f,"")) for f in fields):return n
        except (subprocess.SubprocessError,ET.ParseError):pass
        time.sleep(.25)
    raise RuntimeError("Missing UI: "+regex)
def shot(name):
    raw=subprocess.check_output(["adb","exec-out","screencap","-p"],timeout=25)
    assert raw.startswith(b"\x89PNG\r\n\x1a\n")
    p=A/(name+".png");p.write_bytes(raw);return p
def rows():
    nodes=list(dump().iter("node"))
    buttons=[n for n in nodes if n.get("resource-id","").endswith(":id/materialButton") and n.get("clickable")=="true"]
    codes=[n for n in nodes if n.get("resource-id","").endswith(":id/code") and n.get("text")]
    result={}
    for button in buttons:
        x,y=point(button)
        if not codes or y<300 or y>1775:continue
        nearest=min(codes,key=lambda n:abs(point(n)[1]-y))
        if abs(point(nearest)[1]-y)<45:result[nearest.get("text")]=button
    return result
def current():
    raw=adb("shell","run-as",P,"cat","shared_prefs/"+P+"_preferences.xml",check=False)
    if not raw.startswith("<?xml") and not raw.startswith("<map"):return set()
    element=ET.fromstring(raw).find("./string[@name='Favorites']")
    return set(json.loads(element.text or "{}")) if element is not None else set()
def verify(expected):
    end=time.monotonic()+8
    while time.monotonic()<end:
        actual=current()
        if actual==set(expected):return
        time.sleep(.15)
    assert actual==set(expected),"Stored favorite codes mismatch: expected "+str(sorted(expected))+" actual "+str(sorted(actual))
def button(code):
    deadline=time.monotonic()+14
    while time.monotonic()<deadline:
        found=rows().get(code)
        if found is not None:return found
        time.sleep(.2)
    raise RuntimeError("Favorite button not visible for "+code)
def yellow(img,node):
    x,y,X,Y=bounds(node)
    image=Image.open(img).convert("RGB")
    pixels=image.crop((x,y,X,Y)).getdata()
    return sum(1 for r,g,b in pixels if r>175 and 115<g<245 and b<120 and r>g)
def launch(folder):
    adb("uninstall",P,check=False)
    adb("install",folder+"/app/build/outputs/apk/debug/app-debug.apk")
    adb("shell","am","start","-W","-n",ACT)
    wait("^Regions$")
    deadline=time.monotonic()+15
    while time.monotonic()<deadline:
        r=rows()
        if len(r)>=3:return list(r)[:3]
        time.sleep(.25)
    raise RuntimeError("Fewer than three visible locale buttons")
def toggle(code,expected):
    tap(button(code));verify(expected);time.sleep(.3)
def swipe(up):
    adb("shell","input","swipe","540","1530" if up else "470","540","470" if up else "1530","350")
    time.sleep(.5)
stage="baseline"
try:
    save()
    a,b,c=launch("before-src")
    toggle(a,{a})
    selected=shot("before-selected")
    selected_count=yellow(selected,button(a))
    assert selected_count>10,"Unable to identify selected star color"
    toggle(a,set())
    removed=shot("before-removed")
    removed_count=yellow(removed,button(a))
    save(before_selected_yellow=selected_count,before_removed_yellow=removed_count,
         baseline_tint_defect=removed_count>10)
    stage="fixed"
    a,b,c=launch("after-src")
    toggle(a,{a})
    selected=shot("after-selected");assert yellow(selected,button(a))>10
    toggle(a,set())
    removed=shot("after-removed");assert yellow(removed,button(a))<=10,"An unselected star still has yellow tint"
    toggle(a,{a});toggle(b,{a,b});toggle(c,{a,b,c});toggle(b,{a,c})
    r=button(b);x,y=point(r)
    # Consecutive taps on the same row must alternate against the latest stored state.
    adb("shell",f"input tap {x} {y}; input tap {x} {y}")
    verify({a,c})
    shot("after-repeated-taps")
    for _ in range(3):swipe(True)
    visible=rows();assert visible and not (set(visible)&{a,c})
    scroll_photo=shot("after-recycled-rows")
    assert all(yellow(scroll_photo,node)<=10 for node in visible.values()),"A recycled unselected star is yellow"
    for _ in range(4):swipe(False)
    for code in (a,c):assert yellow(shot("after-scroll-return"),button(code))>10
    assert yellow(shot("after-scroll-return"),button(b))<=10
    tap(wait("^FAVORITE$"))
    deadline=time.monotonic()+15
    while time.monotonic()<deadline:
        if set(rows())=={a,c}:break
        time.sleep(.25)
    assert set(rows())=={a,c},"Favorite tab did not match persisted state"
    shot("after-favorite-tab")
    toggle(a,{c})
    deadline=time.monotonic()+10
    while time.monotonic()<deadline:
        if set(rows())=={c}:break
        time.sleep(.25)
    assert set(rows())=={c}
    shot("after-remove-from-favorites")
    adb("shell","am","force-stop",P)
    adb("shell","am","start","-W","-n",ACT);wait("^Regions$")
    verify({c})
    save(fixed_tint=True,rapid_toggle=True,recycling=True,favorites_tab=True,persistence=True)
    print(json.dumps(RESULT))
except Exception as exc:
    save(failed=True,stage=stage,error=str(exc))
    try:
        shot("failure")
        (A/"failure-ui.xml").write_text(ET.tostring(dump(),encoding="unicode"))
    except Exception:pass
    raise

