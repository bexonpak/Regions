"""Verify the real Android wireless-debugging screen, notification reply, and language grant."""
import json, os, pathlib, re, subprocess, time, xml.etree.ElementTree as ET

A=pathlib.Path("artifacts"); A.mkdir(exist_ok=True)
P="io.github.bexonpak.regions"; ACT=P+"/.feature.regions.MainActivity"
RESULT={"before_sha":os.environ["BEFORE_SHA"],"after_sha":os.environ["AFTER_SHA"]}
stage="initial"
def save(**kw):
    RESULT.update(kw); (A/"result.json").write_text(json.dumps(RESULT,indent=2))
def adb(*args, check=True, timeout=55):
    return subprocess.run(["adb",*args],check=check,timeout=timeout,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True).stdout.strip()
def dump():
    adb("shell","uiautomator","dump","/sdcard/regions-wifi.xml")
    return ET.fromstring(adb("shell","cat","/sdcard/regions-wifi.xml"))
def wait(regex, fields=("text","content-desc"), timeout=45):
    end=time.monotonic()+timeout; pattern=re.compile(regex,re.I)
    while time.monotonic()<end:
        try:
            for n in dump().iter("node"):
                if any(pattern.search(n.get(f,"")) for f in fields): return n
        except (subprocess.SubprocessError,ET.ParseError): pass
        time.sleep(.5)
    raise RuntimeError("Missing UI control: "+regex)
def tap(n):
    a,b,c,d=map(int,re.findall(r"\d+",n.get("bounds","")))
    adb("shell","input","tap",str((a+c)//2),str((b+d)//2))
def shot(name):
    raw=subprocess.check_output(["adb","exec-out","screencap","-p"],timeout=25)
    assert raw.startswith(b"\x89PNG\r\n\x1a\n"); (A/(name+".png")).write_bytes(raw)
def launch(folder):
    adb("uninstall",P,check=False)
    adb("install",folder+"/app/build/outputs/apk/debug/app-debug.apk")
    adb("shell","am","start","-W","-n",ACT)
    wait("^Regions$")
def instructions():
    tap(wait("^How to do$"))
    wait("^Permission required$")
def permission():
    out=adb("shell","dumpsys","package",P)
    return bool(re.search(r"android\.permission\.CHANGE_CONFIGURATION: granted=true",out))
def check_grant():
    end=time.monotonic()+60
    while time.monotonic()<end:
        if permission(): return
        time.sleep(1)
    raise RuntimeError("Real CHANGE_CONFIGURATION permission not granted")
def lang():
    config=adb("shell","am","get-config")
    match=re.search(r"(?:^|[- ])([a-z]{2})-r([A-Z]{2})(?=-|$)",config,re.M)
    if match:
        return match.group(1)+"-"+match.group(2)
    return adb("shell","getprop","persist.sys.locale")
try:
    save()
    # Android 12 uses a no-op DevelopmentSettingsDisabledActivity until the actual
    # Build number preference enables the real Settings component. A global
    # settings put alone leaves that component disabled.
    stage="enable-developer-options"
    adb("shell","am","start","-W","-a","android.settings.DEVICE_INFO_SETTINGS")
    build_number=None
    for _ in range(4):
        try:
            build_number=wait("^Build number$",timeout=5)
            break
        except RuntimeError:
            adb("shell","input","swipe","540","1530","540","450","350")
    if build_number is None:
        # On this exact 1080x1920 Android 12 image the About emulated device
        # screen's live Up time row can prevent UIAutomator reaching idle.
        # Verified screenshot from run 52235434437 shows Build number at the
        # bottom after scrolling. Check the system screen and size first,
        # scroll to the end, then use the observed row coordinate.
        assert "1080x1920" in adb("shell","wm","size")
        top=adb("shell","dumpsys","activity","activities")
        assert re.search(r"(?:mResumedActivity|topResumedActivity).*com\.android\.settings/[^\n]*DeviceInfo",top,re.I), "About device is not foreground"
        for _ in range(5):
            adb("shell","input","swipe","540","1530","540","450","350")
        shot("developer-options-setup")
        for _ in range(7):
            adb("shell","input","tap","340","1620")
            time.sleep(.3)
    else:
        for _ in range(7):
            tap(build_number)
            time.sleep(.3)
    time.sleep(1)
    resolved=adb("shell","cmd","package","resolve-activity","--brief","-a","android.settings.APPLICATION_DEVELOPMENT_SETTINGS")
    assert "DevelopmentSettingsDisabledActivity" not in resolved and "com.android.settings/" in resolved, "Developer options component stayed disabled after actual Build number taps"
    assert adb("shell","settings","get","global","development_settings_enabled")=="1", "Developer options setting not enabled"
    save(developer_options_ready=True)
    adb("shell","svc","wifi","enable")
    stage="before"
    launch("before-src"); instructions(); shot("before-permission-dialog")
    stage="after"
    launch("after-src"); instructions(); wait("^Wi-Fi ADB$"); shot("after-permission-dialog")
    assert not permission()
    stage="wireless-settings"
    button=wait(r":id/wifiAdbButton$",fields=("resource-id",))
    assert button.get("clickable")=="true" and button.get("enabled")=="true"
    tap(button)
    # The button starts the app-owned authorization service. On devices where the
    # automatic Settings activity does not stay open, use the actual notification
    # action rather than launching a privileged or separate test-only intent.
    try:
        wait("Developer options|Wireless debugging",timeout=10)
        save(settings_opened_from_app=True)
    except RuntimeError:
        adb("shell","cmd","statusbar","expand-notifications")
        wait("Regions Wi-Fi ADB|Enable Wireless debugging",timeout=15)
        shot("authorization-notification")
        tap(wait("^Developer options$",timeout=10))
        wait("Developer options|Wireless debugging",timeout=20)
        save(settings_opened_from_notification=True)
    def wireless_page():
        return any(re.search(r"^Use wireless debugging$|^Pair device with pairing code$",n.get("text",""),re.I)
                   for n in dump().iter("node"))
    if not wireless_page():
        for _ in range(9):
            try:
                tap(wait("^Wireless debugging$",timeout=5))
                if wireless_page(): break
            except RuntimeError: pass
            adb("shell","input","swipe","540","1500","540","450","350")
        else: raise RuntimeError("Wireless debugging unavailable inside Developer options")
    stage="enable-wireless-debugging"
    def enabled_pair_node():
        for n in dump().iter("node"):
            if re.fullmatch("Pair device with pairing code",n.get("text",""),re.I) and n.get("enabled")=="true":
                # Settings may put the disabled/clickable flag on the parent row.
                return n
        return None
    # Determine the actual user-facing switch state, not only whether the pairing label exists.
    tree=dump()
    switches=[n for n in tree.iter("node") if n.get("checkable")=="true" and n.get("class","").endswith("Switch")]
    if switches and switches[0].get("checked")!="true":
        tap(switches[0])
    elif not enabled_pair_node():
        tap(wait("^Use wireless debugging$",timeout=8))
    try: tap(wait("^Allow$",timeout=6))
    except RuntimeError: pass
    stage="open-pairing-dialog"
    tap(wait("^Pair device with pairing code$",timeout=30))
    # Do not print, save, or capture the active pairing code.
    stage="get-pairing-code"
    code=wait(r"^[0-9]{6}$",timeout=20).get("text")
    assert re.fullmatch(r"[0-9]{6}",code)
    stage="notification-pairing"
    adb("shell","cmd","statusbar","expand-notifications")
    # Check only this app's notification and NSD state. Avoid saving any
    # active PIN or complete notification dump from the OS.
    def pairing_diagnostics():
        def safe(s):
            return re.sub(r"(?<![0-9])[0-9]{6}(?![0-9])", "[redacted]", s)
        diagnostics={}
        for key, args, pattern in [
            ("nsd", ("shell","dumpsys","servicediscovery"), r"adb-tls|discover|resolv|register|client"),
            ("adb", ("shell","logcat","-d","-s","NsdService:V","AdbDebuggingManager:V","AdbPairingThread:V","mdnsd:V","RegionsWiFiAdb:V"),r"adb-tls|discover|resolv|register|pairing|mdns|RegionsWiFiAdb"),
            ("notification", ("shell","dumpsys","notification"),r"io.github.bexonpak.regions|Regions Wi-Fi ADB|Enter code|Enter pairing code|Enable Wireless debugging|pairing code"),
        ]:
            try:
                raw=adb(*args,timeout=12)
                diagnostics[key]=[safe(line) for line in raw.splitlines() if re.search(pattern,line,re.I)][-100:]
            except Exception as exc:
                diagnostics[key]=[type(exc).__name__]
        try:
            diagnostics["ui"]=[safe(n.get("text","")+" "+n.get("content-desc",""))
                for n in dump().iter("node")
                if re.search(r"Regions|Wi-Fi ADB|pairing code|Developer options|Cancel|Expand",n.get("text","")+" "+n.get("content-desc",""),re.I)]
        except Exception: pass
        (A/"pairing-diagnostics.json").write_text(json.dumps(diagnostics,indent=2))
    try:
        reply=wait("^Enter code$|^Enter pairing code$",timeout=15)
    except RuntimeError:
        # Expand a collapsed app notification using the UI control only.
        try:
            notif=wait("^Regions Wi-Fi ADB$",timeout=4)
            a,b,c,d=map(int,re.findall(r"\d+",notif.get("bounds","")))
            x=(a+c)//2; y=(b+d)//2
            adb("shell","input","swipe",str(x),str(y),str(x),str(min(y+400,1720)),"400")
        except RuntimeError: pass
        try:
            reply=wait("^Enter code$|^Enter pairing code$",timeout=20)
        except RuntimeError:
            pairing_diagnostics()
            raise
    # Capture only after the real pairing code is no longer visible.
    tap(reply)
    wait("6-digit pairing code",timeout=10)
    adb("shell","input","text",code)
    code=None
    # Inline reply generally has the SystemUI send button with content description Send.
    tap(wait("^Send$|^Send reply$",timeout=15))
    stage="verify-granted"
    check_grant()
    save(paired_and_granted=True)
    adb("shell","cmd","statusbar","expand-notifications")
    try:
        wait("Permission granted",timeout=20); shot("notification-success")
        save(success_notification_visible=True)
    except RuntimeError:
        save(success_notification_visible=False)
    # Return via the actual result notification, which clears the Settings
    # activity. A plain am start can reuse the task with Settings still on top.
    try:
        tap(wait("Permission granted",timeout=5))
    except RuntimeError:
        adb("shell","cmd","statusbar","collapse")
    def reopen_regions():
        adb("shell","cmd","statusbar","collapse")
        adb("shell","am","start","-W","-f","0x14000000","-n",ACT)
        try:
            wait("^Regions$",timeout=10)
        except RuntimeError:
            # A user relaunch is safe here. Revalidate persisted permission
            # before checking language change; no shell grants are performed.
            adb("shell","am","force-stop",P)
            adb("shell","am","start","-W","-n",ACT)
            wait("^Regions$",timeout=15)
        assert permission(), "Configuration permission was not retained"
    reopen_regions()
    time.sleep(2)
    assert not any(n.get("text","")=="Permission required" for n in dump().iter("node")), "Permission banner still visible after actual grant"
    shot("after-grant")
    # Check actual reversible system language change using Regions, not a shell grant or locale command.
    stage="language"
    original=lang()
    assert original.lower().startswith("en"), "Expected English on a fresh emulator"
    tap(wait("^Search$",fields=("content-desc","text")))
    adb("shell","input","text","fr_FR")
    tap(wait(r"^French \(France\)$|^fr_FR$"))
    deadline=time.monotonic()+15
    while time.monotonic()<deadline and not lang().startswith("fr"): time.sleep(.5)
    assert lang().startswith("fr"),"System locale did not change to French"
    shot("actual-french-system-language")
    # Return to original locale using the app if possible.
    reopen_regions()
    try:
        tap(wait("^Search$|^Rechercher$",fields=("content-desc","text"),timeout=8))
        adb("shell","input","text","en_US")
        tap(wait(r"^English \(United States\)$|^anglais \(États-Unis\)$|^en_US$",timeout=12))
        deadline=time.monotonic()+15
        while time.monotonic()<deadline and not lang().startswith("en"): time.sleep(.5)
    finally:
        assert lang().startswith("en"),"Could not restore English through the app"
    save(language_changed=True,language_restored=True)
    assert RESULT.get("success_notification_visible"), "Permission granted but result notification not visible"
    print(json.dumps(RESULT))
except Exception as exc:
    save(failed=True,stage=stage,error=str(exc))
    # Do not capture a visible pairing code on a failed pairing-stage test.
    if stage not in ("get-pairing-code","open-pairing-dialog","notification-pairing","verify-granted") or permission():
        try:
            shot("failure")
            (A/"failure-ui.xml").write_text(ET.tostring(dump(),encoding="unicode"))
        except Exception: pass
    raise






