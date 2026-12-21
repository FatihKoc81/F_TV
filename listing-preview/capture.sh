#!/usr/bin/env bash
set -euo pipefail
adb install -r play/build/outputs/apk/debug/play-debug.apk
adb shell wm size 1080x1920
adb shell wm density 420
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell am start -W -n com.fatihkoc.ftvplayer/com.iptvplayer.play.PlayActivity
"$RUNNER_TEMP/ftv-graphics/bin/python" listing-preview/capture.py
