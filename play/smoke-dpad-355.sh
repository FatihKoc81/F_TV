#!/usr/bin/env bash
# Use from CI repo root. Requires installed candidate and active Android emulator.
set -euo pipefail
adb shell wm size 1920x1080
adb shell wm density 240
adb shell wm dismiss-keyguard
adb shell am force-stop com.fatihkoc.ftvplayer
adb shell am start -W -n com.fatihkoc.ftvplayer/com.iptvplayer.app.MainActivity
python3 - <<'PY'
import subprocess, time, re, xml.etree.ElementTree as ET
def run(*args):
    return subprocess.check_output(["adb",*args],timeout=30)
def focused():
    for _ in range(5):
        try:
            p="/data/local/tmp/ftv-focus.xml"
            run("shell","uiautomator","dump",p)
            root=ET.fromstring(run("shell","cat",p))
            def bounds(n):
                return tuple(map(int,re.findall(r"\d+",n.attrib["bounds"])))
            hero_labels = [bounds(n) for n in root.iter("node") if n.attrib.get("text") == "M3U / IPTV listesi ekle"]
            def label(n):
                return " ".join(" ".join((part.attrib.get("text",""),part.attrib.get("content-desc",""))) for part in n.iter("node")).strip()
            for n in root.iter("node"):
                if n.attrib.get("focused")=="true" and n.attrib.get("package")=="com.fatihkoc.ftvplayer":
                    x,y,r,b=bounds(n)
                    if x<r and y<b:
                        return (x,y,r,b,label(n),any(x<=((hx+hr)//2)<=r and y<=((hy+hb)//2)<=b for hx,hy,hr,hb in hero_labels))
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        time.sleep(.2)
    raise AssertionError("F TV focus disappeared")
def press(key):
    run("shell","input","keyevent","KEYCODE_DPAD_"+key)
    return focused()
press("UP")
for _ in range(5):
    top=focused()
    if top[1]<220: break
    press("UP")
else: raise AssertionError("UP never reached navigation from fresh launch")
for key in ["RIGHT","LEFT"]:
    neighbor=press(key)
    if neighbor!=top and neighbor[1]<220:
        top=neighbor
        break
else: raise AssertionError("Top bar no longer responds horizontally")
for _ in range(4):
    hero=press("DOWN")
    assert "M3U / IPTV listesi ekle" in hero[4] or hero[5], ("DOWN did not reach original hero from nav",hero)
    row=press("DOWN")
    assert row != hero and row[1] > hero[1], ("DOWN did not reach first row",row)
    up=press("UP")
    assert "M3U / IPTV listesi ekle" in up[4] or up[5], ("UP did not return to hero",up)
    top=press("UP")
    assert top[1]<220, ("UP did not return from hero to nav",top)
print("Visible TV focus: nav LEFT/RIGHT, DOWN to hero/row, UP to hero/nav, four full cycles")
PY
