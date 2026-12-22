#!/usr/bin/env bash
set -euo pipefail
shopt -s nullglob
apks=(play/build/outputs/apk/debug/*.apk)
test_apks=(play/build/outputs/apk/androidTest/debug/*.apk)
test "${#apks[@]}" -eq 1 && test "${#test_apks[@]}" -eq 1
adb install -r "${apks[0]}"
adb install -r "${test_apks[0]}"
adb shell wm size 1920x1080
adb shell wm density 240
adb shell wm dismiss-keyguard
adb shell am force-stop com.fatihkoc.ftvplayer
adb shell pm clear com.fatihkoc.ftvplayer | grep -Fxq Success
adb logcat -v brief AndroidRuntime:E ActivityManager:W lmkd:I '*:S' >"${RUNNER_TEMP:-/tmp}/ftv-tv-logcat.txt" &
log_child=$!
trap 'kill "$log_child" 2>/dev/null || true' EXIT
adb shell am instrument -w com.fatihkoc.ftvplayer.test/com.iptvplayer.app.TvPopulatedNavigationFixture | tee /tmp/ftv-populated-result.txt
grep -Fq 'Populated TV navigation passed: three deep-row/recycled-hero cycles with horizontal navigation.' /tmp/ftv-populated-result.txt
