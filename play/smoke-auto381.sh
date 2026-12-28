#!/bin/bash
set -euo pipefail
mkdir -p play-tv-screens
if [ "$1" = tv ]; then adb shell wm size 1920x1080; adb shell wm density 240; fi
adb shell wm dismiss-keyguard
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable || true
adb install play/build/outputs/apk/debug/*.apk
adb install play/build/outputs/apk/androidTest/debug/*.apk
adb shell am instrument -w -e auto381 1 com.fatihkoc.ftvplayer.test/com.iptvplayer.app.TvPopulatedNavigationFixture | tee play-tv-screens/auto-$1.txt
for shot in automatic-start automatic-films; do adb pull /sdcard/Android/data/com.fatihkoc.ftvplayer/files/ftv-evidence/ftv-fixture-381-$shot.png play-tv-screens/381-$1-$shot.png; test -s play-tv-screens/381-$1-$shot.png; done
grep -F "AUTO381 PASSED" play-tv-screens/auto-$1.txt
adb logcat -d -b crash > play-tv-screens/crash-$1.txt
! grep -F 'Process: com.fatihkoc.ftvplayer,' play-tv-screens/crash-$1.txt
