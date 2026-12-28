#!/bin/bash
set -euo pipefail
mkdir -p evidence
# Emulator runner can report boot before Android package manager is responsive.
for i in $(seq 1 30); do
    if adb shell cmd package list packages >/dev/null 2>&1 && [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; then break; fi
    test "$i" -lt 30
    sleep 2
done
if [ "$1" != phone ]; then adb shell wm size 1920x1080; adb shell wm density "$1"; fi
adb shell wm dismiss-keyguard
# Fresh emulator, system-only onboarding confirmation (no app behavior changed).
if [ "$1" = phone ]; then
    adb shell settings put secure immersive_mode_confirmations confirmed
    adb shell settings put secure anr_show_background 0
    adb shell am force-stop com.google.android.apps.nexuslauncher || true
fi
adb shell cmd connectivity airplane-mode disable || true
adb shell svc wifi enable || true
PKG=${PKG:-com.iptvplayer.app}
adb install candidate/old.apk
adb shell dumpsys package "$PKG" | grep versionCode=381
adb install candidate/test.apk
adb shell am instrument -w -e seed382 1 "$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture" | tee evidence/seed.txt
grep -F 'SEED382 PASSED' evidence/seed.txt
adb shell am force-stop "$PKG"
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
adb shell dumpsys package "$PKG" | grep versionCode=382
adb shell am instrument -w -e rollback382 1 "$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture" | tee evidence/rollback.txt
for shot in restored-home restored-category artwork-failure; do adb pull /sdcard/Android/data/$PKG/files/ftv-evidence/ftv-fixture-382-$shot.png evidence/382-$shot.png || true; done
grep -F 'RESTORE382 PASSED' evidence/rollback.txt
grep -F 'tiny verified no-TR badge only with unchanged rank' evidence/rollback.txt
test -s evidence/382-restored-home.png
test -s evidence/382-restored-category.png
adb logcat -d -b crash > evidence/crash.txt
! grep -F "Process: $PKG," evidence/crash.txt
adb shell am force-stop "$PKG"
adb shell am instrument -w -e player382 1 "$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture" | tee evidence/player.txt
for shot in film-player series-player player-settings film-first-edge film-last-edge series-first-edge series-last-edge missing-control report-choice report-result; do adb pull /sdcard/Android/data/$PKG/files/ftv-evidence/382-$shot.png evidence/382-$shot.png || true; done
grep -F 'PLAYER382 ALL GATES PASSED' evidence/player.txt
for shot in film-player series-player player-settings; do test -s evidence/382-$shot.png; done
adb shell am force-stop "$PKG"
adb shell am instrument -w -e reportPersist382 1 "$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture" | tee evidence/report-restart.txt
grep -F 'REPORT382 RESTART PASSED' evidence/report-restart.txt
adb logcat -d -b crash > evidence/crash-final.txt
! grep -F "Process: $PKG," evidence/crash-final.txt
