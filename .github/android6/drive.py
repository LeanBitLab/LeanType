#!/usr/bin/env python3
"""Drives a debug build on an Android 6 emulator and collects screenshots, screen texts and crashes in result/."""
import glob, html, os, re, subprocess, sys, time

PKG = "com.leanbitlab.leantype.debug"
IME = PKG + "/helium314.keyboard.latin.LatinIME"
SETTINGS = PKG + "/helium314.keyboard.settings.SettingsActivity"
OUT = "result"
SCREENS = [s for s in open(os.path.join(os.path.dirname(__file__), "screens.txt")).read().split() if s]
BAD = re.compile(r"FATAL EXCEPTION|NoSuchMethodError|NoClassDefFoundError|NoSuchFieldError|VerifyError|"
                 r"AbstractMethodError|ANR in com\.leanbitlab|Fatal signal")
failures = []
os.makedirs(OUT, exist_ok=True)


def adb(*a, timeout=60):
    try:
        return subprocess.run(["adb", *a], capture_output=True, timeout=timeout).stdout
    except subprocess.TimeoutExpired:
        print("timeout:", a)
        return b""


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout).decode(errors="replace").replace("\r", "")


def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p"))


def nodes():
    sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml")
    xml = sh("cat /sdcard/u.xml")
    res = []
    for n in re.findall(r"<node [^>]*>", xml):
        g = lambda k: html.unescape((re.search(rf' {k}="([^"]*)"', n) or [0, ""])[1])
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", g("bounds"))[:4])
        res.append(dict(text=g("text") or g("content-desc"), cls=g("class"), id=g("resource-id"),
                        x=(x1 + x2) // 2, y=(y1 + y2) // 2))
    return res


def texts():
    return [n["text"] for n in nodes() if n["text"]]


def tap(x, y):
    sh(f"input tap {x} {y}")


def click(pattern, tries=6):
    for _ in range(tries):
        for n in nodes():
            if re.search(pattern, n["text"]):
                tap(n["x"], n["y"])
                time.sleep(1.5)
                return True
        time.sleep(1)
    print("   not found:", pattern, "|", texts()[:25])
    return False


def check(name, ok, info=""):
    print(("PASS " if ok else "FAIL ") + name, info, flush=True)
    if not ok:
        failures.append(name)


def crashes(name):
    """Saves the log since the last call and reports crashes in it."""
    log = adb("logcat", "-d", "-v", "time").decode(errors="replace")
    adb("logcat", "-c")
    with open(f"{OUT}/log-{name}.txt", "w") as f:
        f.write(log)
    lines = log.splitlines()
    hits = [i for i, l in enumerate(lines) if BAD.search(l)]
    for i in hits[:3]:
        print("\n".join("    " + l[:220] for l in lines[i:i + 12]))
    return not hits


def open_screen(route=None):
    sh(f"am force-stop {PKG}")
    extra = f"--es screen {route}" if route else ""
    sh(f"am start -W -n {SETTINGS} --ez from_ime true {extra}")
    time.sleep(3)


def step(name, fn):
    try:
        fn()
    except Exception as e:
        check(name, False, repr(e))
    shot(name)
    check(name + ": no crash", crashes(name))


def setup():
    print("Android", sh("getprop ro.build.version.release").strip(), "api", sh("getprop ro.build.version.sdk").strip(),
          sh("wm size").strip(), sh("wm density").strip())
    apk = glob.glob("app/build/outputs/apk/standard/debug/*.apk")[0]
    out = adb("install", "-r", "-g", apk, timeout=300).decode(errors="replace")
    check("install", "Success" in out, out[-200:])
    sh(f"ime enable {IME}")
    sh(f"ime set {IME}")
    check("keyboard selected", IME in sh("settings get secure default_input_method"))


def wizard():
    sh(f"am start -W -n {SETTINGS}")
    time.sleep(4)
    print("  ", texts()[:15])


def typing():
    open_screen()
    click("^Search$")
    time.sleep(3)
    shown = "mInputShown=true" in sh("dumpsys input_method")
    check("keyboard shows", shown)
    w, h = map(int, re.findall(r"\d+", sh("wm size"))[-2:])
    win = sh("dumpsys window InputMethod")
    print("  ", re.findall(r"mGivenContentInsets=\S+|mFrame=\S+ ?\S*|touchable region=\S+", win)[:4])
    shot("typing-before")
    # rows as fractions of the screen; the exact place does not matter, only that letters arrive
    for fx, fy in ((.25, .70), (.35, .70), (.45, .76), (.55, .76), (.35, .82), (.45, .82)):
        tap(int(w * fx), int(h * fy))
        time.sleep(.3)
    time.sleep(1)
    field = [n["text"] for n in nodes() if "EditText" in n["cls"]]
    check("letters arrive in the field", bool(field and re.search(r"\w{3}", field[0])), str(field))


def backup():
    open_screen("advanced")
    if not click("^Backup and restore$"):
        return check("backup", False, "screen")
    click("^Backup$")
    time.sleep(3)
    shot("backup-picker")
    print("   picker:", texts()[:20])
    click("(?i)^save$")
    time.sleep(8)
    made = sh("find /sdcard/ -name 'LeanType*backup*.zip' -exec ls -l {} \\;").strip()
    check("backup file written", ".zip" in made, made)
    shot("backup-done")
    click("^Backup and restore$")
    click("^Restore$")
    time.sleep(3)
    shot("restore-picker")
    print("   picker:", texts()[:20])
    picked = click("LeanType.*backup.*zip")
    time.sleep(6)
    t = texts()
    check("restore without error", picked and "Error" not in t, str(t[:12]))


def main():
    setup()
    adb("logcat", "-c")
    step("wizard", wizard)
    step("typing", typing)
    for s in SCREENS:
        def visit(s=s):
            open_screen(s)
            t = texts()
            check("screen " + s, len(t) > 1, str(t[:5]))
        step("screen-" + s, visit)
    step("backup", backup)
    print("\nFAILED:" if failures else "\nALL PASSED", *failures, sep="\n  ")
    sys.exit(1 if failures else 0)


main()
