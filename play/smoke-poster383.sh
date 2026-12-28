#!/bin/bash
set -euo pipefail
mkdir -p evidence
for i in $(seq 1 30);do
    if adb shell cmd package list packages >/dev/null 2>&1 && [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ];then break;fi
    test "$i" -lt 30
    sleep 2
done
if [ "$1" != phone ]; then adb shell wm size 1920x1080; adb shell wm density "$1"; fi
adb shell wm dismiss-keyguard
if [ "$1" = phone ];then
    adb shell settings put secure immersive_mode_confirmations confirmed
    adb shell settings put secure anr_show_background 0
    adb shell am force-stop com.google.android.apps.nexuslauncher || true
fi
adb shell cmd connectivity airplane-mode disable || true
adb shell svc wifi enable || true
PKG=com.fatihkoc.ftvplayer
adb install candidate/old.apk
adb shell dumpsys package "$PKG" | grep versionCode=382
adb install candidate/test.apk
RUNNER="$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture"
adb shell am instrument -w -e seed382 1 -e poster383 1 "$RUNNER" | tee evidence/seed.txt
grep -F 'SEED382 PASSED' evidence/seed.txt
adb shell am force-stop "$PKG"
if [ "$1" != phone ];then
    adb shell am instrument -w -e rollback382 1 -e poster383 1 -e observeBroken382 1 "$RUNNER" | tee evidence/baseline.txt
    adb pull /sdcard/Android/data/$PKG/files/ftv-evidence/ftv-fixture-383-before.png evidence/383-before.png
    grep -F 'POSTER383 BASELINE REPRODUCED' evidence/baseline.txt
    adb shell am force-stop "$PKG"
fi
adb shell cmd package list packages -U "$PKG" | awk -v p="$PKG" '$1=="package:"p {print $2}' > evidence/uid-before.txt
test -s evidence/uid-before.txt
adb shell dumpsys package "$PKG" | grep -m1 firstInstallTime > evidence/first-before.txt || true
adb install -r candidate/new.apk | tee evidence/upgrade.txt
grep Success evidence/upgrade.txt
adb shell cmd package list packages -U "$PKG" | awk -v p="$PKG" '$1=="package:"p {print $2}' > evidence/uid-after.txt
test -s evidence/uid-after.txt
adb shell dumpsys package "$PKG" | grep -m1 firstInstallTime > evidence/first-after.txt || true
cmp evidence/uid-before.txt evidence/uid-after.txt
cmp evidence/first-before.txt evidence/first-after.txt
adb shell dumpsys package "$PKG" | grep versionCode=383
adb shell am instrument -w -e rollback382 1 -e poster383 1 "$RUNNER" | tee evidence/recovered.txt
for shot in 383-eight-recovered 382-restored-home 382-restored-category 382-artwork-failure; do
    adb pull /sdcard/Android/data/$PKG/files/ftv-evidence/ftv-fixture-$shot.png evidence/$shot.png || true
done
grep -F 'RESTORE382 PASSED' evidence/recovered.txt
grep -F 'tiny verified no-TR badge only with unchanged rank' evidence/recovered.txt
if [ "$1" != phone ];then grep -F 'POSTER383 EIGHT NATIVE CARDS PAINTED' evidence/recovered.txt;test -s evidence/383-eight-recovered.png;fi
test -s evidence/382-restored-home.png;test -s evidence/382-restored-category.png
adb logcat -d -b crash > evidence/crash.txt
! grep -F "Process: $PKG," evidence/crash.txt
if [ "$1" = 240 ];then
    adb shell am force-stop "$PKG"
    adb shell am instrument -w -e posterQueue383 1 "$RUNNER" | tee evidence/queue.txt
    grep -F 'POSTER383 QUEUE PASSED' evidence/queue.txt
fi
