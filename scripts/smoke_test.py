#!/usr/bin/env python3
"""Walks a TV running mpv-droid through its screens and reports any crash.

    scripts/smoke_test.py 192.168.64.47:5555

It takes over the TV for a few minutes and starts streams, so run it when
nobody is watching. The app's saved settings are backed up first and put back
at the end (the debug build allows `run-as`). Needs only adb and Python 3.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "dev.kdmn.mpvdroid"
SERIAL = sys.argv[1] if len(sys.argv) > 1 else "192.168.64.47:5555"
SOURCES = {0: "Source 1", 1: "Source 2", 2: "All sources"}
problems = []


def adb(*args, timeout=60, binary=False):
    try:
        out = subprocess.run(["adb", "-s", SERIAL, *args], capture_output=True, timeout=timeout).stdout
    except subprocess.TimeoutExpired:
        return b"" if binary else ""
    return out if binary else out.decode("utf-8", "replace")


def sh(command, timeout=60):
    return adb("shell", command, timeout=timeout)


def key(*names, pause=0.6):
    for name in names:
        sh(f"input keyevent KEYCODE_{name}")
        time.sleep(pause)


def long_ok():
    sh("input keyevent --longpress KEYCODE_DPAD_CENTER")
    time.sleep(1.5)


def screen():
    """Visible texts and their centres, from a UI dump."""
    for _ in range(3):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1")
        xml = sh("cat /sdcard/ui.xml")
        if "<hierarchy" in xml:
            break
        time.sleep(1)
    else:
        return []
    nodes = []
    for node in ET.fromstring(xml[xml.index("<hierarchy"):]).iter("node"):
        text = node.get("text") or node.get("content-desc") or ""
        left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
        nodes.append((text, (left + right) // 2, (top + bottom) // 2, node.get("resource-id", "").split("/")[-1]))
    return nodes


def find(needle):
    for text, x, y, ident in screen():
        if needle.lower() in text.lower() or needle == ident:
            return x, y
    return None


def tap(needle, wait=1.5):
    spot = find(needle)
    if spot:
        sh(f"input tap {spot[0]} {spot[1]}")
        time.sleep(wait)
    return spot is not None


def check(step):
    """Records a crash or a dead app after [step]; restarts the app so the walk goes on."""
    crash = adb("logcat", "-d", "-b", "crash")
    running = sh(f"pidof {PKG}").strip()
    if PKG in crash:
        trace = [line[-160:] for line in crash.splitlines() if "Exception" in line or "mpvdroid." in line][:6]
        problems.append((step, "crash", trace))
        adb("logcat", "-b", "crash", "-c")
        print(f"  CRASH   {step}")
        launch()
    elif not running:
        problems.append((step, "app stopped", []))
        print(f"  STOPPED {step}")
        launch()
    else:
        print(f"  ok      {step}")


def launch(wait=25):
    sh(f"monkey -p {PKG} -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1")
    time.sleep(wait)


def restart(source):
    sh(f"am force-stop {PKG}")
    sh(f"run-as {PKG} sed -i 's/name=\"source\" value=\"[0-9]*\"/name=\"source\" value=\"{source}\"/' shared_prefs/mpv_droid.xml")
    launch()


def to_video():
    for _ in range(6):
        names = [t for t, *_ in screen()]
        if find("Stay") and not find("Playback menu"):
            tap("Stay")
        elif any(n.startswith(("Playback menu", "Channels", "Audio", "Subtitles", "Settings", "Follow", "Search")) for n in names):
            key("BACK")
        else:
            return


def open_menu(item):
    to_video()
    long_ok()
    if not find("Playback menu"):
        long_ok()
    if not find(item):
        key(*["DPAD_DOWN"] * 16, pause=0.12)
    if not tap(item, 2):
        print(f"  (menu item not found: {item})")
        return False
    return True


def walk(name):
    print(f"\n== {name}")
    for item in ("Audio:", "Subtitles:", "Video:", "Channels:", "Follow teams", "Stream information",
                 "Statistics", "Settings", "Second stream", "Reload playlist", "Check for updates"):
        if open_menu(item):
            if item in ("Audio:", "Subtitles:", "Video:"):
                key("DPAD_CENTER")
            time.sleep(1.5 if item != "Reload playlist" else 12)
            check(f"{name}: {item}")
        to_video()
    # transport bar and channel list
    key("DPAD_UP")
    for button in ("channelsButton", "settingsButton", "nextButton", "previousButton"):
        key("DPAD_UP")
        if tap(button, 2):
            check(f"{name}: bar {button}")
            key("BACK")
        to_video()
    key("DPAD_UP")
    if tap("channelsButton", 2):
        check(f"{name}: channel list")
        for _ in range(2):
            long_ok()  # favourite on, then off
        check(f"{name}: favourite toggle")
        tap("searchButton", 2)
        sh("input text a")
        key("ENTER")
        time.sleep(1)
        check(f"{name}: search")
        key("BACK", "BACK")
    to_video()
    if open_menu("Change URL"):
        check(f"{name}: address screen")
        key("BACK")
        check(f"{name}: back from address screen")


def main():
    print(f"mpv-droid smoke test on {SERIAL}")
    adb("connect", SERIAL)
    backup = adb("exec-out", "run-as", PKG, "tar", "cf", "-", "shared_prefs", binary=True)
    if len(backup) < 1000:
        sys.exit("Could not back up the app's settings; is this the debug build?")
    try:
        adb("logcat", "-b", "crash", "-c")
        for source, name in SOURCES.items():
            restart(source)
            check(f"{name}: start")
            walk(name)
    finally:
        sh(f"am force-stop {PKG}")
        subprocess.run(["adb", "-s", SERIAL, "exec-in", "run-as", PKG, "tar", "xf", "-"], input=backup, capture_output=True)
        launch(10)
        print("\nSettings restored.")
    if problems:
        print(f"\n{len(problems)} problem(s):")
        for step, kind, trace in problems:
            print(f" - {step}: {kind}")
            for line in trace:
                print(f"     {line}")
        sys.exit(1)
    print("\nNo crashes.")


if __name__ == "__main__":
    main()
