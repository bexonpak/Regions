"""Capture the actual app on one disposable Android emulator and check authorization."""
import json
import os
import pathlib
import re
import subprocess
import time
import urllib.request
import xml.etree.ElementTree as ET

ARTIFACTS = pathlib.Path("artifacts")
ARTIFACTS.mkdir(exist_ok=True)
PACKAGE = "io.github.bexonpak.regions"
ACTIVITY = PACKAGE + "/.feature.regions.MainActivity"
MANAGER = "moe.shizuku.privileged.api"
result = {
    "before_sha": os.environ["BEFORE_SHA"],
    "after_sha": os.environ["AFTER_SHA"],
    "before_screenshot": False,
    "after_screenshot": False,
    "authorization_prompt": False,
    "configuration_permission_granted": False,
    "system_language_changed": False,
    "system_language_restored": False,
}
result_path = ARTIFACTS / "result.json"

def update(**kwargs):
    result.update(kwargs)
    result_path.write_text(json.dumps(result, indent=2))

def adb(*args, check=True, timeout=40):
    return subprocess.run(
        ["adb", *args], check=check, timeout=timeout, stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT, text=True
    ).stdout.strip()

def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/regions-ui.xml")
    xml = adb("shell", "cat", "/sdcard/regions-ui.xml")
    return ET.fromstring(xml), xml

def wait_for(pattern, *, timeout=45, fields=("text", "content-desc"), package=None, resource_id=None):
    regex = re.compile(pattern, re.IGNORECASE)
    until = time.monotonic() + timeout
    last = ""
    while time.monotonic() < until:
        try:
            tree, last = dump()
            for node in tree.iter("node"):
                if package and node.get("package") != package:
                    continue
                if resource_id and node.get("resource-id") != resource_id:
                    continue
                if any(regex.search(node.get(field, "")) for field in fields):
                    return node
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        time.sleep(1)
    (ARTIFACTS / "last-ui.xml").write_text(last)
    raise RuntimeError("UI element was not found: " + pattern)

def tap(node):
    bounds = list(map(int, re.findall(r"\d+", node.get("bounds", ""))))
    if len(bounds) != 4:
        raise RuntimeError("No tap bounds from recorded UI")
    adb("shell", "input", "tap", str((bounds[0]+bounds[2])//2), str((bounds[1]+bounds[3])//2))

def capture(name):
    time.sleep(0.5)
    png = subprocess.check_output(["adb", "exec-out", "screencap", "-p"], timeout=20)
    if not png.startswith(b"\x89PNG\r\n\x1a\n"):
        raise RuntimeError("Did not obtain a real PNG screenshot")
    (ARTIFACTS / (name + ".png")).write_bytes(png)
    try:
        _, xml = dump()
        (ARTIFACTS / (name + ".xml")).write_text(xml)
    except (subprocess.SubprocessError, ET.ParseError):
        pass

def is_granted():
    info = adb("shell", "dumpsys", "package", PACKAGE)
    return re.search(r"android\.permission\.CHANGE_CONFIGURATION:\s+granted=true", info) is not None

def launch():
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "am", "start", "-W", "-n", ACTIVITY)

def open_permission_dialog():
    tap(wait_for(r"^how to do$", package=PACKAGE))
    wait_for(r"permission required", package=PACKAGE)
    wait_for(r"adb shell pm grant", package=PACKAGE)

def install_regions(folder):
    adb("uninstall", PACKAGE, check=False)
    apk = folder + "/app/build/outputs/apk/debug/app-debug.apk"
    print(adb("install", apk))
    launch()
    if is_granted():
        raise RuntimeError("Expected a fresh install without configuration permission")

def start_shizuku():
    shizuku = ARTIFACTS.parent / "shizuku-release.apk"
    urllib.request.urlretrieve(os.environ["SHIZUKU_APK_URL"], shizuku)
    print(adb("install", str(shizuku)))
    adb("shell", "monkey", "-p", MANAGER, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(4)
    # Official Shizuku adb start command from the v13.6.0 release instructions.
    command = 'pm_path=$(pm path moe.shizuku.privileged.api) && apk_path=${pm_path#package:} && $(dirname "$apk_path")/lib/*/libshizuku.so'
    output = adb("shell", command, timeout=70)
    (ARTIFACTS / "shizuku-start.txt").write_text(output)
    time.sleep(4)
    adb("shell", "monkey", "-p", MANAGER, "-c", "android.intent.category.LAUNCHER", "1")
    capture("shizuku-manager")

def system_configuration():
    return adb("shell", "am", "get-config")


def wait_for_system_language(qualifier, *, timeout=35):
    until = time.monotonic() + timeout
    latest = ""
    while time.monotonic() < until:
        latest = system_configuration()
        if re.search(r"(?:^|[-\s])" + re.escape(qualifier) + r"(?:-|,|\s|$)", latest.splitlines()[0]):
            return latest
        time.sleep(1)
    raise RuntimeError("System configuration did not switch to " + qualifier + ": " + latest[:250])


def select_locale(code):
    launch()
    search = wait_for(r"^" + re.escape(PACKAGE + ":id/search") + r"$", fields=("resource-id",), package=PACKAGE)
    tap(search)
    wait_for(r"search_src_text$", fields=("resource-id",), package=PACKAGE)
    adb("shell", "input", "text", code)
    option = wait_for(r"^" + re.escape(code) + r"$", fields=("text",), package=PACKAGE, resource_id=PACKAGE + ":id/code")
    # Verify the actual matching row and tap the locale code, not its favorite icon.
    assert option.get("resource-id") == PACKAGE + ":id/code", "Unexpected locale row"
    capture("select-" + code)
    tap(option)


def capture_settings(name, expected_text):
    adb("shell", "am", "start", "-W", "-a", "android.settings.SETTINGS")
    wait_for(expected_text, package="com.android.settings", timeout=30)
    capture(name)

try:
    update()
    install_regions("before-src")
    open_permission_dialog()
    tree, xml = dump()
    assert "grant with shizuku" not in xml.lower()
    capture("before")
    update(before_screenshot=True)

    install_regions("after-src")
    open_permission_dialog()
    wait_for(r"^grant with shizuku$", package=PACKAGE)
    capture("after")
    update(after_screenshot=True)

    start_shizuku()
    launch()
    open_permission_dialog()
    tap(wait_for(r"^grant with shizuku$", package=PACKAGE))
    # The permission confirmation belongs to the Shizuku manager on this test emulator.
    allow = wait_for(r"^(allow|allow all the time|allow only this time|always allow|while using the app)$", package=MANAGER, timeout=35)
    capture("authorization-prompt")
    update(authorization_prompt=True)
    # Rotate while the genuine manager prompt is displayed, then find the same target again.
    adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
    adb("shell", "settings", "put", "system", "user_rotation", "1")
    time.sleep(2)
    capture("authorization-after-rotation")
    allow = wait_for(r"^(allow|allow all the time|allow only this time|always allow|while using the app)$", package=MANAGER, timeout=25)
    tap(allow)
    until = time.monotonic() + 35
    while time.monotonic() < until and not is_granted():
        time.sleep(1)
    if not is_granted():
        capture("grant-failed")
        raise RuntimeError("CHANGE_CONFIGURATION was not granted after authentic Shizuku authorization")
    update(configuration_permission_granted=True)
    adb("shell", "settings", "put", "system", "user_rotation", "0")
    time.sleep(2)
    capture("grant-success")
    print("Verified Shizuku authorization and actual configuration permission")
    original = wait_for_system_language("en-rUS")
    (ARTIFACTS / "system-config-before.txt").write_text(original)
    update(system_config_before=original.splitlines()[0])
    capture_settings("settings-before-language-switch", r"^Settings$|Network & internet")
    select_locale("fr_FR")
    changed = wait_for_system_language("fr-rFR")
    (ARTIFACTS / "system-config-french.txt").write_text(changed)
    update(system_language_changed=True, system_config_french=changed.splitlines()[0])
    capture_settings("settings-french", r"Paramètres|Réseau et Internet")
    select_locale("en_US")
    restored = wait_for_system_language("en-rUS")
    (ARTIFACTS / "system-config-restored.txt").write_text(restored)
    update(system_language_restored=True, system_config_restored=restored.splitlines()[0])
    capture_settings("settings-restored", r"^Settings$|Network & internet")
    print("Verified real system-wide language change to French and restoration to English through Regions UI")
except Exception as exc:
    update(error=str(exc))
    try:
        capture("failure-screen")
    except Exception:
        pass
    raise
