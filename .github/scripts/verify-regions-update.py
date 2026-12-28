"""Drive actual Regions UI on a disposable emulator, with live and controlled HTTP responses."""
import json
import os
import pathlib
import re
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET

ARTIFACTS = pathlib.Path("artifacts")
ARTIFACTS.mkdir(exist_ok=True)
PACKAGE = "io.github.bexonpak.regions"
ACTIVITY = PACKAGE + "/.feature.regions.MainActivity"
result = {"before_sha": os.environ["BEFORE_SHA"], "after_sha": os.environ["AFTER_SHA"]}
def update(**kwargs):
    result.update(kwargs)
    (ARTIFACTS / "result.json").write_text(json.dumps(result, indent=2))
def adb(*args, check=True, timeout=55):
    return subprocess.run(["adb", *args], check=check, timeout=timeout, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True).stdout.strip()
def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/regions-update.xml")
    xml=adb("shell", "cat", "/sdcard/regions-update.xml")
    return ET.fromstring(xml),xml
def wait_for(pattern, *, timeout=55, fields=("text", "content-desc"), package=PACKAGE):
    regex=re.compile(pattern, re.IGNORECASE)
    until=time.monotonic()+timeout
    last=""
    while time.monotonic()<until:
        try:
            tree,last=dump()
            for node in tree.iter("node"):
                if package and node.get("package")!=package: continue
                if any(regex.search(node.get(field,"")) for field in fields): return node
        except (subprocess.SubprocessError, ET.ParseError): pass
        time.sleep(.5)
    (ARTIFACTS/"last-ui.xml").write_text(last)
    raise RuntimeError("UI element not found: "+pattern)
def tap(node):
    bounds=list(map(int,re.findall(r"\d+",node.get("bounds",""))))
    assert len(bounds)==4
    adb("shell","input","tap",str((bounds[0]+bounds[2])//2),str((bounds[1]+bounds[3])//2))
def capture(name):
    png=subprocess.check_output(["adb","exec-out","screencap","-p"],timeout=25)
    assert png.startswith(b"\x89PNG\r\n\x1a\n")
    (ARTIFACTS/(name+".png")).write_bytes(png)
    _,xml=dump()
    (ARTIFACTS/(name+".xml")).write_text(xml)
def launch():
    adb("shell","am","force-stop",PACKAGE)
    adb("shell","am","start","-W","-n",ACTIVITY)
    wait_for(r"^Regions$|^Update available$")
def install(folder, launch_app=True):
    adb("uninstall",PACKAGE,check=False)
    adb("install",folder+"/app/build/outputs/apk/debug/app-debug.apk")
    if launch_app: launch()
def overflow():
    # Confirm the overflow is actually displayed before attempting a menu item.
    for attempt in range(3):
        _, xml = dump()
        if "Open Source License" in xml:
            return
        tap(wait_for(r"^More options$", fields=("content-desc",)))
        try:
            wait_for(r"Open Source License", timeout=7, package=None)
            return
        except RuntimeError:
            pass
    adb("shell", "input", "keyevent", "82")
    wait_for(r"Open Source License", timeout=10, package=None)
def manual():
    overflow()
    tap(wait_for(r"^Check for updates$", package=None))
def fixture(body):
    cmd="mkdir -p files && printf %s "+shlex.quote(body)+" > files/update-test-response"
    adb("shell", "run-as "+PACKAGE+" sh -c "+shlex.quote(cmd))
def release(code, name):
    return json.dumps({"tag_name":f"v{code}-{name}","draft":False,"prerelease":False,"html_url":"https://example.invalid/"})
def assert_versions(latest):
    wait_for(r"Current version: 1\.0\.0")
    wait_for(r"Latest version: "+re.escape(latest))
def dismiss(label="OK"):
    tap(wait_for("^"+label+"$"))
    wait_for("^Regions$")
try:
    update()
    install("before-src")
    overflow()
    _,xml=dump()
    assert "Check for updates" not in xml
    capture("before-menu")
    update(before_menu=True)
    install("after-src")
    overflow()
    wait_for("^Check for updates$", package=None)
    capture("after-menu")
    tap(wait_for("^Check for updates$"))
    live=wait_for("You.re up to date|Could not check for updates|No release found|Update available",timeout=70)
    live_title=live.get("text")
    capture("live-result")
    update(live_result=live_title)
    if live_title=="You’re up to date":
        assert_versions("1.0.0")
    if live_title=="Update available":
        wait_for("Latest version:")
    install("fixture-src",False)
    fixture(release(1,"1.0.0"))
    launch()
    manual()
    wait_for(r"You.re up to date")
    assert_versions("1.0.0")
    capture("fixture-current")
    update(fixture_current=True)
    dismiss()
    fixture(release(2,"1.0.1"))
    manual()
    wait_for("^Update available$")
    assert_versions("1.0.1")
    wait_for("^View release$")
    capture("fixture-update")
    update(fixture_update=True)
    adb("shell","settings","put","system","accelerometer_rotation","0")
    adb("shell","settings","put","system","user_rotation","1")
    wait_for("^Update available$")
    assert_versions("1.0.1")
    adb("shell","settings","put","system","user_rotation","0")
    wait_for("^Update available$")
    capture("fixture-rotation")
    update(rotation_ok=True)
    dismiss("Later")
    fixture("HTTP 403")
    manual()
    wait_for("Could not check for updates")
    capture("fixture-error")
    update(fixture_error=True)
    dismiss()
    fixture("HTTP 404")
    manual()
    wait_for("^No release found$")
    dismiss()
    update(fixture_no_release=True)
    adb("shell","pm","clear",PACKAGE)
    fixture(release(2,"1.0.1"))
    launch()
    wait_for("^Update available$")
    capture("fixture-automatic")
    dismiss("Later")
    launch()
    # The second launch should not display the update dialog again.
    time.sleep(2)
    _,xml=dump()
    assert "Update available" not in xml
    update(automatic_check=True, daily_throttle=True)
    print(json.dumps(result))
except Exception:
    update(failed=True)
    try:capture("failure")
    except Exception:pass
    raise

