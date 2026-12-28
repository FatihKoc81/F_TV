#!/usr/bin/env bash
set -euo pipefail
shopt -s nullglob
apks=(play/build/outputs/apk/debug/*.apk)
test "${#apks[@]}" -eq 1
# sys.boot_completed can precede PackageManager readiness on the runner.
for _ in {1..30}; do
    if adb shell pm path android 2>/dev/null | grep -q '^package:'; then
        package_ready=true
        break
    fi
    sleep 1
done
if [[ "${package_ready:-}" != true ]]; then
    echo 'Android PackageManager did not become ready after boot' >&2
    exit 1
fi
adb install "${apks[0]}"
adb shell wm size 1080x1920
adb shell wm density 420
adb shell wm dismiss-keyguard
adb shell am start -W -n com.fatihkoc.ftvplayer/com.iptvplayer.app.MainActivity
python3 - <<'PY'
import subprocess, time, re, xml.etree.ElementTree as ET
ad=lambda *args: subprocess.check_output(['adb',*args],timeout=22)
launcher_closed=False
text=""
for _ in range(9):
    try:
        ad('shell','uiautomator','dump','/data/local/tmp/ftv-354.xml')
        text=ad('shell','cat','/data/local/tmp/ftv-354.xml').decode()
        # A freshly booted emulator can show a *system launcher* ANR above an
        # otherwise successfully launched F TV. Dismiss only that exact dialog
        # once, then relaunch normally and require the original F TV assertions.
        if "Pixel Launcher isn't responding" in text:
            if launcher_closed:
                raise SystemExit("Pixel Launcher ANR repeated after one bounded recovery")
            nodes=list(ET.fromstring(text).iter('node'))
            title=next((n for n in nodes if n.get("resource-id")=="android:id/alertTitle" and n.get("text")=="Pixel Launcher isn't responding" and n.get("package")=="android"),None)
            close=next((n for n in nodes if n.get("resource-id")=="android:id/aerr_close" and n.get("package")=="android"),None)
            if title is None or close is None:
                raise SystemExit("Could not identify exact external launcher ANR")
            x,y,r,b=map(int,re.findall(r"\d+",close.get("bounds")))
            ad('shell','input','tap',str((x+r)//2),str((y+b)//2))
            launcher_closed=True
            ad('shell','am','start','-W','-n','com.fatihkoc.ftvplayer/com.iptvplayer.app.MainActivity')
            print("Recovered once from external Pixel Launcher ANR; F TV tests still required")
            time.sleep(2)
            continue
        if "android:id/aerr_close" in text:
            raise SystemExit("Unexpected application ANR during F TV startup: "+text[:1200])
        if all(x in text for x in ('Ana Sayfa','Filmler','KENDİ YAYINLARIN','IPTV hesabı ekle')):
            assert 'PARAZİT' not in text and 'Güncellemeleri denetle' not in text and 'En yüksek puanlı 1000 film' not in text
            print('Fresh install opened the header, truthful empty hero and single IPTV action (no fake TOP 1000 heading)')
            break
    except subprocess.SubprocessError:
        pass
    time.sleep(2)
else:
    print(text[:7000])
    raise SystemExit('Restored empty startup UI was not visible')
PY
python3 - <<'PY'
import re, subprocess, time, xml.etree.ElementTree as ET
def adb(*args):
    return subprocess.check_output(['adb', *args], timeout=25)
def nodes():
    path = '/data/local/tmp/ftv-354-menu.xml'
    adb('shell','uiautomator','dump',path)
    return list(ET.fromstring(adb('shell','cat',path)).iter('node'))
def find(label):
    return next(n for n in nodes() if label in (n.get('text'), n.get('content-desc')))
def bounds(n):
    return list(map(int,re.findall(r'\d+',n.get('bounds'))))
def tap(n):
    x,y,a,b = bounds(n)
    adb('shell','input','tap',str((x+a)//2),str((y+b)//2))
tap(find('Menü'))
time.sleep(1)
privacy= bounds(find('Gizlilik Politikası'))
update = find('Güncellemeleri denetle')
assert bounds(update)[1] > privacy[1], 'update check must follow privacy'
tap(update)
time.sleep(4)
activity = adb('shell','dumpsys','activity','activities').decode()
assert any('ResumedActivity' in line and ('com.android.vending' in line or 'com.android.chrome' in line or 'com.android.browser' in line) for line in activity.splitlines()), 'No Play or browser hand-off'
print('Original logo menu order verified; update action handed off to Play/browser')
PY
