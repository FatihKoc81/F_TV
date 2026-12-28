#!/bin/bash
set -euo pipefail
mkdir -p evidence
if [ "$1" != phone ]; then adb shell wm size 1920x1080; adb shell wm density "$1"; fi
adb shell wm dismiss-keyguard
adb shell cmd connectivity airplane-mode disable || true
adb shell svc wifi enable || true
PKG=com.fatihkoc.ftvplayer
adb install candidate/old.apk
adb shell dumpsys package "$PKG" | grep versionCode=381
adb install candidate/test.apk
adb shell am instrument -w -e seed382 1 "$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture" | tee evidence/seed.txt
grep -F 'SEED382 PASSED' evidence/seed.txt
adb shell am force-stop "$PKG"
adb shell dumpsys package "$PKG" | grep -m1 userId= > evidence/uid-before.txt
adb shell dumpsys package "$PKG" | grep -m1 firstInstallTime > evidence/first-before.txt
adb install -r candidate/new.apk | tee evidence/upgrade.txt
grep Success evidence/upgrade.txt
adb shell dumpsys package "$PKG" | grep -m1 userId= > evidence/uid-after.txt
adb shell dumpsys package "$PKG" | grep -m1 firstInstallTime > evidence/first-after.txt
cmp evidence/uid-before.txt evidence/uid-after.txt
cmp evidence/first-before.txt evidence/first-after.txt
adb shell dumpsys package "$PKG" | grep versionCode=382
adb shell am instrument -w -e rollback382 1 "$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture" | tee evidence/rollback.txt
for shot in restored-home restored-category; do adb pull /sdcard/Android/data/$PKG/files/ftv-evidence/ftv-fixture-382-$shot.png evidence/382-$shot.png || true; done
grep -F 'RESTORE382 PASSED' evidence/rollback.txt
grep -F 'tiny verified no-TR badge only with unchanged rank' evidence/rollback.txt
test -s evidence/382-restored-home.png
test -s evidence/382-restored-category.png
adb logcat -d -b crash > evidence/crash.txt
! grep -F "Process: $PKG," evidence/crash.txt
