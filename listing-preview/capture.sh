#!/usr/bin/env bash
set -euo pipefail
shopt -s nullglob
apks=(play/build/outputs/apk/debug/*.apk)
test "${#apks[@]}" -eq 1
adb install -r "${apks[0]}"
adb shell wm size 1080x1920
adb shell wm density 420
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell am start -W -n com.fatihkoc.ftvplayer/com.iptvplayer.play.PlayActivity
"$RUNNER_TEMP/ftv-graphics/bin/python" listing-preview/capture.py
