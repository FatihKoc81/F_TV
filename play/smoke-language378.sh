#!/bin/bash
set -euo pipefail
mkdir -p play-tv-screens
adb shell wm size 1920x1080
adb shell wm density "$1"
adb shell wm dismiss-keyguard
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable || true
adb install play/build/outputs/apk/debug/*.apk
adb install play/build/outputs/apk/androidTest/debug/*.apk
adb shell am instrument -w -e language378 1 com.fatihkoc.ftvplayer.test/com.iptvplayer.app.TvPopulatedNavigationFixture | tee "play-tv-screens/language-$1.txt"
grep -F 'TURKISH-FIRST50 UI VERIFIED' "play-tv-screens/language-$1.txt"
grep -F 'Real grid: D-pad across first 50 all Turkish' "play-tv-screens/language-$1.txt"
adb logcat -d -b crash > "play-tv-screens/crash-$1.txt"
! grep -F 'Process: com.fatihkoc.ftvplayer,' "play-tv-screens/crash-$1.txt"
