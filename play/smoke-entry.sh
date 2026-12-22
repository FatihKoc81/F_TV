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
import subprocess, time
ad=lambda *args: subprocess.check_output(['adb',*args],timeout=22)
for _ in range(6):
    try:
        ad('shell','uiautomator','dump','/data/local/tmp/ftv-354.xml')
        text=ad('shell','cat','/data/local/tmp/ftv-354.xml').decode()
        if all(x in text for x in ('Ana Sayfa','Filmler','KENDİ YAYINLARIN','En yüksek puanlı 1000 film')):
            assert 'PARAZİT' not in text and 'Güncellemeleri denetle' not in text
            print('Fresh install opened the restored original header, empty hero and TOP 1000 layout')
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
