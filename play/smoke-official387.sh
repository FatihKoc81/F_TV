#!/bin/bash
set -euo pipefail
bash play/smoke-carousel387.sh "$1"
# This reset affects ONLY the isolated CI emulator fixture, never a user device.
PKG=com.fatihkoc.ftvplayer
adb shell am force-stop "$PKG"
adb shell pm clear "$PKG" | grep Success
adb shell am instrument -w -e official386 1 "$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture" | tee evidence/official.txt
grep -F 'OFFICIAL386 REAL ART PASSED' evidence/official.txt
grep -F 'OFFICIAL386 NATIVE GATE PASSED' evidence/official.txt
adb logcat -d -b crash > evidence/final-crash.txt
! grep -F "Process: $PKG," evidence/final-crash.txt
