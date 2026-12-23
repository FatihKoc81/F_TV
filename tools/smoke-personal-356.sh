#!/usr/bin/env bash
set -euo pipefail
PKG=com.iptvplayer.app
TEST_PKG=com.iptvplayer.app.test
OLD=verified/F-TV-350.apk
NEW=verified/F-TV-1.0.356-personal.apk
TEST=verified/personal-instrumentation.apk
OUT=verified/test-evidence
mkdir -p "$OUT"
adb shell pm list features > "$OUT/tv-features.txt"
grep -Fq android.software.leanback "$OUT/tv-features.txt"
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 31
adb shell wm size 1920x1080
adb shell wm density 240
adb shell wm dismiss-keyguard
# This entire operation targets only an ephemeral CI emulator. No real device or user data.
adb install -r "$OLD"
adb install -r "$TEST"
adb shell am instrument -w -e mode seed350 "$TEST_PKG/com.iptvplayer.app.PersonalUpgradeFixture" | tee "$OUT/seed350.txt"
grep -Fq 'Original signed 350 seeded with synthetic lists' "$OUT/seed350.txt"
# Crucial: no uninstall/clear between old and new. Android verifies original signing identity.
adb install -r "$NEW" | tee "$OUT/replace350.txt"
grep -Fq 'Success' "$OUT/replace350.txt"
adb shell am instrument -w -e mode verify356 "$TEST_PKG/com.iptvplayer.app.PersonalUpgradeFixture" | tee "$OUT/verify356.txt"
grep -Fq 'SIGNED 350 -> 356 UPGRADE DATA PRESERVED:' "$OUT/verify356.txt"
# Also start the actual release over preserved synthetic data, before clean navigation testing.
adb shell am force-stop "$PKG"
adb shell am start -W -n "$PKG/com.iptvplayer.app.MainActivity" | tee "$OUT/launch356.txt"
grep -Fq 'Status: ok' "$OUT/launch356.txt"
sleep 8
adb shell pidof "$PKG" | grep -Eq '[0-9]+'
adb exec-out screencap -p > "$OUT/updated-home.png"
# Separate clean regression scenario in the disposable emulator only. The data
# preservation proof has already completed and been saved; no real device is reset.
adb shell am force-stop "$PKG"
adb shell pm clear "$PKG" | grep -Fxq Success
adb shell am instrument -w -e mode prepare356 "$TEST_PKG/com.iptvplayer.app.PersonalUpgradeFixture" | tee "$OUT/prepare.txt"
grep -Fq 'Clean synthetic D-pad test configuration ready.' "$OUT/prepare.txt"
adb logcat -v brief AndroidRuntime:E ActivityManager:W lmkd:I '*:S' > "$OUT/logcat.txt" &
log_child=$!
trap 'kill "$log_child" 2>/dev/null || true' EXIT
adb shell am instrument -w "$TEST_PKG/com.iptvplayer.app.TvPopulatedNavigationFixture" | tee "$OUT/populated-tv.txt"
grep -Fq 'Personal HTTP and HTTPS account encoding; synthetic local HTTP Xtream authentication and catalog passed.' "$OUT/populated-tv.txt"
grep -Fq 'Populated TV navigation passed: three deep-row/recycled-hero cycles with horizontal navigation.' "$OUT/populated-tv.txt"
grep -Fq 'Asynchronous bad poster removed; exact surviving neighbors remained navigable.' "$OUT/populated-tv.txt"
grep -Fq 'Rapid mixed keys did not lock focus; UP recovered the hero.' "$OUT/populated-tv.txt"
grep -Fq 'Real CENTER opened exact selected card; BACK closed details and recovered remote focus.' "$OUT/populated-tv.txt"
grep -Fq 'Rendered white focus outlines verified in TOP1000 and deep genre.' "$OUT/populated-tv.txt"
grep -Fq 'TV category grid verified: 8 columns, 3 fully visible rows, fourth row initially hidden; hardware D-pad scrolled to item 24 and returned.' "$OUT/populated-tv.txt"
# The signed release is intentionally not debug/run-as accessible. Instrumented
# test evidence is textual with real physical screenshot assertions in the fixture.
