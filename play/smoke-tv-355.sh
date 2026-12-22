#!/usr/bin/env bash
set -euo pipefail
adb shell pm list features > /tmp/ftv-tv-features.txt
grep -Fq 'feature:android.software.leanback' /tmp/ftv-tv-features.txt
if grep -Fxq 'feature:android.hardware.touchscreen' /tmp/ftv-tv-features.txt; then
  echo 'TV smoke requires an actual non-touch Leanback Android TV system image'
  exit 1
fi
shopt -s nullglob
apks=(play/build/outputs/apk/debug/*.apk)
test "${#apks[@]}" -eq 1
adb install "${apks[0]}"
bash play/smoke-dpad-355.sh
mkdir -p play-tv-screens
adb exec-out screencap -p > play-tv-screens/01-f-tv-ana-sayfa.png
python3 - <<'PY'
from pathlib import Path
from struct import unpack
png = Path("play-tv-screens/01-f-tv-ana-sayfa.png").read_bytes()
assert png.startswith(b"\x89PNG\r\n\x1a\n") and len(png)>10000
assert unpack(">II",png[16:24])==(1920,1080)
PY
