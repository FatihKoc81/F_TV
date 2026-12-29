#!/bin/bash
set -euo pipefail
mkdir -p evidence
for i in $(seq 1 30);do
  if [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ];then break;fi
  sleep 2
done
if [ "$1" != phone ]; then adb shell wm size 1920x1080; adb shell wm density "$1"; fi
adb shell wm dismiss-keyguard
if [ "$1" = phone ];then
  adb shell settings put secure immersive_mode_confirmations confirmed
  adb shell settings put secure anr_show_background 0
  adb shell am force-stop com.google.android.apps.nexuslauncher || true
fi
PKG=com.fatihkoc.ftvplayer
RUNNER="$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture"
adb install candidate/old.apk
adb shell dumpsys package "$PKG" | grep versionCode=384
adb install candidate/test.apk
adb shell am instrument -w -e seed382 1 -e poster383 1 -e artwork385 1 "$RUNNER" | tee evidence/seed.txt
grep -F 'SEED382 PASSED' evidence/seed.txt
adb shell am force-stop "$PKG"
adb shell am instrument -w -e rollback382 1 -e poster383 1 -e artwork385 1 -e observeBroken382 1 "$RUNNER" | tee evidence/baseline.txt
grep -F 'ARTWORK385 OLD BLANK REPRODUCED' evidence/baseline.txt
adb pull /sdcard/Android/data/$PKG/files/ftv-evidence/ftv-fixture-385-old-blank.png evidence/old-blank.png
adb shell am force-stop "$PKG"
adb shell cmd package list packages -U "$PKG" | awk -v p="$PKG" '$1=="package:"p {print $2}' > evidence/uid-before.txt
adb shell dumpsys package "$PKG" | grep -m1 firstInstallTime > evidence/first-before.txt
adb install -r candidate/new.apk | tee evidence/upgrade.txt
grep Success evidence/upgrade.txt
adb shell cmd package list packages -U "$PKG" | awk -v p="$PKG" '$1=="package:"p {print $2}' > evidence/uid-after.txt
adb shell dumpsys package "$PKG" | grep -m1 firstInstallTime > evidence/first-after.txt
test -s evidence/uid-before.txt
cmp evidence/uid-before.txt evidence/uid-after.txt
cmp evidence/first-before.txt evidence/first-after.txt
adb shell dumpsys package "$PKG" | grep versionCode=385
adb shell am instrument -w -e rollback382 1 -e poster383 1 -e artwork385 1 "$RUNNER" | tee evidence/recovered.txt
for shot in 385-native-recovered 383-eight-recovered 382-restored-home 382-restored-category; do
 adb pull /sdcard/Android/data/$PKG/files/ftv-evidence/ftv-fixture-$shot.png evidence/$shot.png || true
done
grep -F 'ARTWORK385 RECOVERY PASSED' evidence/recovered.txt
grep -F 'ROLLBACK382 PASSED' evidence/recovered.txt
test -s evidence/385-native-recovered.png
test -s evidence/382-restored-home.png
if [ "$1" != phone ];then grep -F 'POSTER383 EIGHT NATIVE CARDS PAINTED' evidence/recovered.txt;test -s evidence/383-eight-recovered.png;fi
adb logcat -d -b crash > evidence/crash.txt
! grep -F "Process: $PKG," evidence/crash.txt
