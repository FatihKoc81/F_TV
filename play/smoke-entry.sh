#!/usr/bin/env bash
set -euo pipefail
shopt -s nullglob
apks=(play/build/outputs/apk/debug/*.apk)
test "${#apks[@]}" -eq 1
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
        ad('shell','uiautomator','dump','/data/local/tmp/ftv-353.xml')
        text=ad('shell','cat','/data/local/tmp/ftv-353.xml').decode()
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
