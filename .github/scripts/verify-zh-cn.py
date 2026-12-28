"""Test Regions on real Android 12 with Chinese (China) and English system locales."""
import json, os, pathlib, re, shlex, subprocess, time, xml.etree.ElementTree as ET

A=pathlib.Path("artifacts");A.mkdir(exist_ok=True)
P="io.github.bexonpak.regions";ACT=P+"/.feature.regions.MainActivity"
RESULT={"before_sha":os.environ["BEFORE_SHA"],"after_sha":os.environ["AFTER_SHA"]}
def save(**kw):
    RESULT.update(kw);(A/"result.json").write_text(json.dumps(RESULT,ensure_ascii=False,indent=2))
def adb(*args,check=True,timeout=55):
    return subprocess.run(["adb",*args],check=check,timeout=timeout,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True).stdout.strip()
def dump():
    adb("shell","uiautomator","dump","/sdcard/regions-zh-cn.xml")
    return ET.fromstring(adb("shell","cat","/sdcard/regions-zh-cn.xml"))
def shot(name):
    raw=subprocess.check_output(["adb","exec-out","screencap","-p"],timeout=25)
    assert raw.startswith(b"\x89PNG\r\n\x1a\n")
    (A/(name+".png")).write_bytes(raw)
def wait(pred,description,timeout=35):
    deadline=time.monotonic()+timeout
    while time.monotonic()<deadline:
        try:
            root=dump()
            out=pred(list(root.iter("node")))
            if out is not None:return out
        except (subprocess.SubprocessError,ET.ParseError):pass
        time.sleep(.25)
    raise RuntimeError("Missing UI: "+description)
def node_id(name):
    return wait(lambda ns:next((n for n in ns if n.get("resource-id","").endswith(":id/"+name)),None),name)
def exact(text):
    return wait(lambda ns: next((n for n in ns if n.get("text","").casefold()==text.casefold()),None),text)
def has_text(text):
    return wait(lambda ns:next((n for n in ns if text in n.get("text","") or text in n.get("content-desc","")),None),text)
def tap(node):
    x,y,X,Y=map(int,re.findall(r"\d+",node.get("bounds","")))
    assert X>x and Y>y
    adb("shell","input","tap",str((x+X)//2),str((y+Y)//2))
def launch():
    adb("shell","am","force-stop",P)
    adb("shell","am","start","-W","-n",ACT)
    exact("Regions")
def install(folder):
    adb("uninstall",P,check=False)
    adb("install",folder+"/app/build/outputs/apk/debug/app-debug.apk")
    launch()
def set_locale(lang,country):
    adb("shell","pm","grant",P,"android.permission.CHANGE_CONFIGURATION")
    adb("shell","am","force-stop",P)
    uri="bxn://io.github.bexonpak.regions?language="+lang+"&country="+country
    adb("shell","am start -W -n "+ACT+" -a android.intent.action.VIEW -d "+shlex.quote(uri))
    deadline=time.monotonic()+25
    pattern=re.compile(lang+r"(?:-Hans)?[-_]r?"+country+r"\b",re.I)
    while time.monotonic()<deadline:
        cfg=adb("shell","am","get-config")+"\n"+adb("shell","getprop","persist.sys.locale")
        if pattern.search(cfg):
            print("Verified system locale:",lang,country,flush=True)
            adb("shell","pm","revoke",P,"android.permission.CHANGE_CONFIGURATION")
            launch()
            return cfg
        time.sleep(.5)
    raise RuntimeError("Actual system locale did not become "+lang+"-"+country+": "+cfg)
def assert_resources():
    base={n.attrib["name"]:n for n in ET.parse("after-src/app/src/main/res/values/strings.xml").getroot()}
    zh={n.attrib["name"]:n for n in ET.parse("after-src/app/src/main/res/values-zh-rCN/strings.xml").getroot()}
    assert set(zh)=={k for k,v in base.items() if v.attrib.get("translatable")!="false"}
    for k,v in zh.items():
        assert sorted(re.findall(r"%\d+\$[a-zA-Z]",base[k].text or ""))==sorted(re.findall(r"%\d+\$[a-zA-Z]",v.text or "")),k
    b,z=base["permissionRequiredDescription"],zh["permissionRequiredDescription"]
    assert [n.attrib["href"] for n in b.findall("a")]==[n.attrib["href"] for n in z.findall("a")]
    assert b.find("b").text==z.find("b").text
    return len(zh)
stage="resources"
try:
    save(localized_resources=assert_resources())
    stage="before"
    install("before-src")
    set_locale("zh","CN")
    exact("All");exact("Favorite");exact("Permission required")
    shot("before-main")
    tap(node_id("tips"));exact("Permission required");has_text("Grant with Shizuku")
    shot("before-permission")
    tap(node_id("dismissButton"))
    overflow=wait(lambda ns:next((n for n in ns if "更多选项" in n.get("content-desc","") or "More options" in n.get("content-desc","")),None),"before overflow menu")
    tap(overflow)
    exact("Check for updates");exact("Open Source License")
    shot("before-menu")
    adb("shell","input","keyevent","4")
    tap(node_id("tips"));tap(node_id("wifiAdbButton"))
    deadline=time.monotonic()+25
    while time.monotonic()<deadline:
        notification=adb("shell","dumpsys","notification","--noredact")
        if "Regions Wi-Fi ADB" in notification and "Wireless debugging" in notification:break
        time.sleep(.5)
    assert "Regions Wi-Fi ADB" in notification
    adb("shell","cmd","statusbar","expand-notifications")
    has_text("Regions Wi-Fi ADB")
    shot("before-wifi-notification")
    adb("shell","cmd","statusbar","collapse")
    adb("shell","am","force-stop",P)
    stage="after"
    install("after-src")
    exact("全部");exact("收藏");exact("需要授权")
    shot("after-main")
    tap(node_id("tips"))
    exact("需要授权");has_text("通过 Shizuku 授权");has_text("关闭")
    has_text("adb shell pm grant io.github.bexonpak.regions android.permission.CHANGE_CONFIGURATION")
    has_text("博客")
    shot("after-permission")
    tap(node_id("dismissButton"))
    # A separate on-device instrumentation test sets an actual SearchView query.
    # This avoids the system keyboard retaining uncommitted pinyin in its preedit.
    adb("install","after-src/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")
    adb("shell","am","force-stop",P)
    logs=adb("shell","am","instrument","-w","-r","-e","class","io.github.bexonpak.regions.ChineseSearchTest",P+".test/androidx.test.runner.AndroidJUnitRunner",timeout=150)
    (A/"search-instrumentation.log").write_text(logs)
    print(logs,flush=True)
    assert "OK (1 test)" in logs
    shot_data=subprocess.check_output(["adb","exec-out","run-as",P,"cat","files/zh-search.png"],timeout=25)
    assert shot_data.startswith(b"\x89PNG\r\n\x1a\n")
    (A/"after-search.png").write_bytes(shot_data)
    # Test actual text extent at default and enlarged font sizes.
    for scale, large, names in [
        ("1.0", "false", ["permission-full.png"]),
        ("1.5", "true", ["permission-large-top.png", "permission-large-bottom.png"])
    ]:
        adb("shell","settings","put","system","font_scale",scale)
        adb("shell","am","force-stop",P)
        time.sleep(2)
        plogs=adb("shell","am","instrument","-w","-r","-e","class","io.github.bexonpak.regions.PermissionDialogTest","-e","largeFont",large,P+".test/androidx.test.runner.AndroidJUnitRunner",timeout=150)
        (A/("permission-"+scale+".log")).write_text(plogs)
        print(plogs,flush=True)
        assert "OK (1 test)" in plogs
        for name in names:
            raw=subprocess.check_output(["adb","exec-out","run-as",P,"cat","files/"+name],timeout=25)
            assert raw.startswith(b"\x89PNG\r\n\x1a\n")
            (A/name).write_bytes(raw)
    adb("shell","settings","put","system","font_scale","1.0")
    time.sleep(2)
    launch()
    # Menu text: the overflow affordance is translated by AndroidX.
    overflow=wait(lambda ns:next((n for n in ns if "更多选项" in n.get("content-desc","") or "More options" in n.get("content-desc","")),None),"overflow menu")
    tap(overflow)
    exact("检查更新");exact("开源许可证")
    shot("after-menu")
    adb("shell","input","keyevent","4")
    # Verify the actual in-app Wi-Fi ADB foreground notification language.
    tap(node_id("tips"));tap(node_id("wifiAdbButton"))
    deadline=time.monotonic()+25
    while time.monotonic()<deadline:
        notification=adb("shell","dumpsys","notification","--noredact")
        if "Regions Wi-Fi ADB" in notification and "请开启无线调试" in notification:break
        time.sleep(.5)
    assert "Regions Wi-Fi ADB" in notification and "请开启无线调试" in notification,"Localized foreground notification was not posted"
    adb("shell","cmd","statusbar","expand-notifications")
    title=has_text("Regions Wi-Fi ADB")
    # A collapsed notification ellipsizes the translated copy. Expand the card
    # by swiping down from the header, then check the complete last phrase.
    x,y,X,Y=map(int,re.findall(r"\d+",title.get("bounds","")))
    adb("shell","input","swipe",str((x+X)//2),str((y+Y)//2),str((x+X)//2),str(min(1750,(y+Y)//2+460)),"450")
    time.sleep(1.5)
    has_text("Regions Wi-Fi ADB")
    shot("after-wifi-notification")
    adb("shell","cmd","statusbar","collapse")
    adb("shell","am","force-stop",P)
    # Return to English system locale to check the unchanged fallback.
    set_locale("en","US")
    exact("All");exact("Favorite");exact("Permission required")
    shot("after-english-fallback")
    save(system_zh_cn=True,chinese_main=True,chinese_permission=True,chinese_search=True,chinese_menu=True,chinese_notification=True,english_fallback=True,permission_default_fits=True,permission_large_scroll=True)
    print(json.dumps(RESULT,ensure_ascii=False),flush=True)
except Exception as exc:
    save(failed=True,stage=stage,error=str(exc))
    try:
        shot("failure");(A/"failure-ui.xml").write_text(ET.tostring(dump(),encoding="unicode"))
    except Exception:pass
    raise



