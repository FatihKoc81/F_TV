#!/bin/bash
set -euo pipefail
PKG=com.fatihkoc.ftvplayer
mkdir -p evidence
adb shell wm size 1920x1080
adb shell wm density "$1"
adb shell wm dismiss-keyguard
adb install qa/app387.apk
adb shell dumpsys package "$PKG" | grep versionCode=387
trap 'adb logcat -d -b crash > evidence/crash.txt || true; adb pull "/sdcard/Android/data/$PKG/files/ftv-evidence/." evidence/ || true' EXIT
if [ "$2" = populated ]; then
  adb install qa/populated.apk
  adb shell am instrument -w "$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture" | tee evidence/populated.txt
  ! grep -E 'INSTRUMENTATION_FAILED|FAILURES!!!|INSTRUMENTATION_CODE: 0|shortMsg=' evidence/populated.txt
  grep -F 'INSTRUMENTATION_CODE: -1' evidence/populated.txt
else
  adb install qa/HttpLoginProbe.apk
  adb shell am instrument -w -e adlar bilinmeyen -e suffix "-$1" "$PKG.test/com.iptvplayer.app.HttpLoginProbe" | tee evidence/first.txt
  grep -F 'HTTP DENEMESI TAMAM' evidence/first.txt
  adb shell am force-stop "$PKG"
  adb shell am instrument -w -e mode yeniden -e suffix "-$1" "$PKG.test/com.iptvplayer.app.HttpLoginProbe" | tee evidence/second.txt
  grep -F 'IKINCI ACILIS TAMAM' evidence/second.txt
  adb shell am force-stop "$PKG"
  adb shell am instrument -w -e mode yeniden -e suffix "-third-$1" "$PKG.test/com.iptvplayer.app.HttpLoginProbe" | tee evidence/third.txt
  grep -F 'IKINCI ACILIS TAMAM' evidence/third.txt
  adb pull "/sdcard/Android/data/$PKG/files/ftv-evidence/." evidence/ || true
  adb shell am force-stop "$PKG"
  adb shell pm clear "$PKG" | grep Success
  adb install -r qa/DownJumpProbe.apk
  adb shell am instrument -w -e strict 1 "$PKG.test/com.iptvplayer.app.DownJumpProbe" | tee evidence/jump.txt
  grep -F 'ZIPLAMA YOK' evidence/jump.txt
fi
adb logcat -d -b crash > evidence/crash.txt
! grep -F "Process: $PKG," evidence/crash.txt
