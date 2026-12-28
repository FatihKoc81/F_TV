#!/bin/bash
set -euo pipefail
mkdir -p evidence
adb shell wm size 1920x1080
adb shell wm density 240
adb shell wm dismiss-keyguard
sha256sum -c verified/evidence/sha256.txt
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable || true
adb install verified/previous.apk > evidence/old-install.txt
adb shell am start -W -n "$PKG/com.iptvplayer.app.MainActivity" > evidence/old-launch.txt
grep "Status: ok" evidence/old-launch.txt
adb shell dumpsys package "$PKG" > evidence/package-before.txt
grep -m1 firstInstallTime evidence/package-before.txt > evidence/first-before.txt
grep -m1 userId= evidence/package-before.txt > evidence/uid-before.txt
adb install -r "verified/$APK" > evidence/upgrade.txt
grep Success evidence/upgrade.txt
adb shell dumpsys package "$PKG" > evidence/package-after.txt
grep -m1 firstInstallTime evidence/package-after.txt > evidence/first-after.txt
grep -m1 userId= evidence/package-after.txt > evidence/uid-after.txt
cmp evidence/first-before.txt evidence/first-after.txt
cmp evidence/uid-before.txt evidence/uid-after.txt
adb shell dumpsys package "$PKG" | grep versionCode=${VERSION} > evidence/version.txt
adb shell am force-stop "$PKG"
adb logcat -c
if [ "$MODE" = auto ]; then
  adb install verified/navigation.apk
  adb shell am instrument -w -e auto381 1 "$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture" | tee evidence/auto.txt
  for shot in automatic-start automatic-films; do adb pull /sdcard/Android/data/$PKG/files/ftv-evidence/ftv-fixture-381-$shot.png evidence/381-$shot.png; test -s evidence/381-$shot.png; done
  grep -F "AUTO381 PASSED" evidence/auto.txt
elif [ "$MODE" = language ]; then
  adb install verified/navigation.apk
  adb shell am instrument -w -e language378 1 "$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture" | tee evidence/language.txt
  adb pull /sdcard/Android/data/$PKG/files/ftv-evidence/ftv-fixture-380-verified-language-home.png evidence/380-home.png
  test -s evidence/380-home.png
  grep -F "TURKISH-FIRST50 UI VERIFIED" evidence/language.txt
  grep -F "Real grid: D-pad across first 50 all Turkish" evidence/language.txt
else
  adb install verified/jump.apk
  adb shell am instrument -w -e strict 1 "$PKG.test/com.iptvplayer.app.DownJumpProbe" | tee evidence/jump.txt
  grep -F "ZIPLAMA YOK" evidence/jump.txt
fi
adb logcat -d -b crash > evidence/crash.txt
! grep -F "Process: $PKG," evidence/crash.txt
