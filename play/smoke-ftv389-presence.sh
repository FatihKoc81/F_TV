#!/bin/bash
set -euo pipefail
mkdir -p evidence
for i in $(seq 1 30);do
 if [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ];then break;fi
 sleep 2
done
if [ "$1" != phone ];then adb shell wm size 1920x1080;adb shell wm density "$1";fi
adb shell wm dismiss-keyguard
if [ "$1" = phone ];then
 adb shell settings put secure immersive_mode_confirmations confirmed
 adb shell settings put secure anr_show_background 0
 adb shell am force-stop com.google.android.apps.nexuslauncher || true
fi
PKG=com.fatihkoc.ftvplayer
RUNNER="$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture"
trap 'adb logcat -d -b crash > evidence/crash.txt || true; adb pull "/sdcard/Android/data/$PKG/files/ftv-evidence/." evidence/ || true' EXIT
adb install candidate/old.apk
adb shell dumpsys package "$PKG" | grep versionCode=388
adb install candidate/test.apk
adb shell am instrument -w -e seed382 1 -e poster383 1 -e carousel386 1 -e ftvHero388 1 "$RUNNER" | tee evidence/seed.txt
grep -F 'SEED382 PASSED' evidence/seed.txt
adb shell am force-stop "$PKG"
if [ "$1" = 320 ];then
  # First reproduce the reported idle freeze against the exact installed prior release.
  set +e
  adb shell am instrument -w -e rollback382 1 -e poster383 1 -e carousel386 1 -e ftvHero388 1 "$RUNNER" | tee evidence/old-hero.txt
  set -e
  if grep -F 'F TV hero stayed fixed with default native focus' evidence/old-hero.txt; then
    echo "FTV388 BASELINE: prior native default-focus freeze reproduced" | tee evidence/baseline-status.txt
  else
    grep -F 'FTV388 HERO PASSED' evidence/old-hero.txt
    echo "FTV388 BASELINE: rotation present in this exact fixture run; source rule still corrected" | tee evidence/baseline-status.txt
  fi
  adb shell am force-stop "$PKG"
  # Old diagnostic filled caches. Reset ONLY this isolated synthetic fixture, then seed the exact prior package again before upgrade.
  adb shell pm clear "$PKG" | grep Success
  adb shell am instrument -w -e seed382 1 -e poster383 1 -e carousel386 1 -e ftvHero388 1 "$RUNNER" | tee evidence/reseed.txt
  grep -F "SEED382 PASSED" evidence/reseed.txt
  adb shell am force-stop "$PKG"
fi
adb shell cmd package list packages -U "$PKG" | awk -v p="$PKG" '$1=="package:"p {print $2}' > evidence/uid-before.txt
adb shell dumpsys package "$PKG" | grep -m1 firstInstallTime > evidence/first-before.txt
adb install -r candidate/new.apk | tee evidence/upgrade.txt
grep Success evidence/upgrade.txt
adb shell cmd package list packages -U "$PKG" | awk -v p="$PKG" '$1=="package:"p {print $2}' > evidence/uid-after.txt
adb shell dumpsys package "$PKG" | grep -m1 firstInstallTime > evidence/first-after.txt
test -s evidence/uid-before.txt
cmp evidence/uid-before.txt evidence/uid-after.txt
cmp evidence/first-before.txt evidence/first-after.txt
adb shell dumpsys package "$PKG" | grep versionCode=389
for phase in upgraded reopened;do
  adb shell am force-stop "$PKG"
  reopened=0; [ "$phase" != reopened ] || reopened=1
  adb shell am instrument -w -e rollback382 1 -e poster383 1 -e carousel386 1 -e ftvHero388 1 -e ftvHeroReopened388 "$reopened" "$RUNNER" | tee "evidence/$phase.txt"
  grep -F 'FTV388 HERO PASSED' "evidence/$phase.txt"
  grep -F 'ARTWORK_POLICY386 PASSED' "evidence/$phase.txt"
  grep -F 'ROLLBACK382 PASSED' "evidence/$phase.txt"
  if [ "$1" != phone ];then grep -F 'POSTER383 EIGHT NATIVE CARDS PAINTED' "evidence/$phase.txt";fi
  for shot in 388-hero-auto-0 388-hero-auto-1 388-hero-auto-2 382-restored-home 382-restored-category;do
    adb pull "/sdcard/Android/data/$PKG/files/ftv-evidence/ftv-fixture-$shot.png" "evidence/$phase-$shot.png"
    test -s "evidence/$phase-$shot.png"
  done
done
# Only this isolated disposable emulator is reset for existing official reference gate.
adb shell am force-stop "$PKG"
adb shell pm clear "$PKG" | grep Success
adb shell am instrument -w -e official386 1 "$RUNNER" | tee evidence/official.txt
grep -F 'OFFICIAL386 REAL ART PASSED' evidence/official.txt
grep -F 'OFFICIAL386 NATIVE GATE PASSED' evidence/official.txt
adb logcat -d -b crash > evidence/crash.txt
! grep -F "Process: $PKG," evidence/crash.txt

# Exact same candidate after original native tests; configured production SDK must fail closed on this sideloaded emulator.
adb shell am force-stop "$PKG"
adb shell cmd connectivity airplane-mode enable || true
adb shell svc wifi disable
adb shell svc data disable || true
adb install -r candidate/presence-test.apk
adb shell am instrument -w "$PKG.test/com.iptvplayer.app.FkPlayPresenceGateProbe" | tee evidence/presence-gate.txt
grep -F 'PASS configured Play package sideload fails closed' evidence/presence-gate.txt
grep -F 'INSTRUMENTATION_CODE: -1' evidence/presence-gate.txt
