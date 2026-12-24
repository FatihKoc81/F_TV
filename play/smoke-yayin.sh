#!/usr/bin/env bash
# 1.0.367'nin kendi denemeleri Play sürümünde: sıra sonu (16 film, Tümünü Gör), izlemeye devam, logo; hesaplı film oynar, sunucu 401 verirse bir kez denenip durulur, kayıtlı M3U listesi açılır
set -euo pipefail
adb install -r play/build/outputs/apk/debug/*.apk
adb install -r play/build/outputs/apk/androidTest/debug/*.apk
adb shell wm size 1920x1080; adb shell wm density 240; adb shell wm dismiss-keyguard
adb shell cmd connectivity airplane-mode enable; adb shell svc wifi disable
mkdir -p play-tv-screens
for d in 320 240; do
  adb shell wm density $d; sleep 3; adb shell pm clear com.fatihkoc.ftvplayer
  adb shell am instrument -w -e edge367 1 com.fatihkoc.ftvplayer.test/com.iptvplayer.app.TvPopulatedNavigationFixture | tee play-tv-screens/sira-sonu-$d.txt
  adb pull /sdcard/Android/data/com.fatihkoc.ftvplayer/files/ftv-evidence/. play-tv-screens/ || true
  grep -Fq 'Exact candidate sixteen-card row edges verified.' play-tv-screens/sira-sonu-$d.txt
done
adb shell pm clear com.fatihkoc.ftvplayer
adb shell am instrument -w -e focused365 1 com.fatihkoc.ftvplayer.test/com.iptvplayer.app.TvPopulatedNavigationFixture | tee play-tv-screens/yayin.txt
adb pull /sdcard/Android/data/com.fatihkoc.ftvplayer/files/ftv-evidence/. play-tv-screens/ || true
grep -Fq 'Authorized synthetic MP4 actually played; explicit 401 displayed and never retried' play-tv-screens/yayin.txt
grep -Fq 'Persisted M3U B remote CENTER opened correct list' play-tv-screens/yayin.txt
grep -Fq 'Continue Watching newest series episode only' play-tv-screens/yayin.txt
grep -Fq 'TV logo physical short CENTER opened Home, held CENTER opened Settings without Home.' play-tv-screens/yayin.txt
grep -Fq 'Focused exact-source Test365 checks passed.' play-tv-screens/yayin.txt
