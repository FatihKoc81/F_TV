#!/usr/bin/env bash
set -euo pipefail
shopt -s nullglob
apks=(play/build/outputs/apk/debug/*.apk)
test_apks=(play/build/outputs/apk/androidTest/debug/*.apk)
test "${#apks[@]}" -eq 1 && test "${#test_apks[@]}" -eq 1
adb install -r "${apks[0]}"
adb install -r "${test_apks[0]}"
adb shell wm size 1920x1080
adb shell wm density "${FTV_DENSITY:-240}"
adb shell wm dismiss-keyguard
adb shell am force-stop com.fatihkoc.ftvplayer
adb shell pm clear com.fatihkoc.ftvplayer | grep -Fxq Success
adb logcat -v brief AndroidRuntime:E ActivityManager:W lmkd:I '*:S' >"${RUNNER_TEMP:-/tmp}/ftv-tv-logcat.txt" &
log_child=$!
trap 'kill "$log_child" 2>/dev/null || true' EXIT
set +e
adb shell am instrument -w com.fatihkoc.ftvplayer.test/com.iptvplayer.app.TvPopulatedNavigationFixture | tee /tmp/ftv-populated-result.txt
instrument_status=$?
set -e
mkdir -p play-tv-screens
# These are independently rendered physical TV screenshots, created by the
# instrumentation after the corresponding genuine hardware key transitions.
for name in top1000-focus deep-focus hero-recovered selected-details returned-card category-8x3 top1000-box; do
  dest="play-tv-screens/${name}.png"
  if ! adb exec-out run-as com.fatihkoc.ftvplayer cat "cache/ftv-fixture-${name}.png" > "$dest"; then
    rm -f "$dest"
  fi
done
test "$instrument_status" -eq 0
grep -Fq 'Xtream input: HTTPS candidates and unapproved HTTP refusal passed.' /tmp/ftv-populated-result.txt
grep -Fq 'HTTP login: approved account, HTTP channels and M3U link, wrong password, unapproved and foreign redirect rejection passed.' /tmp/ftv-populated-result.txt
grep -Fq 'Loopback TLS verified: genuine anonymous Xtream API, unknown 401, generic/redirect/hostname rejection, successful auth and wrong-password rejection.' /tmp/ftv-populated-result.txt
grep -Fq 'Eight equal ranked films fully visible; single TOP/1000/TÜMÜ box, focus edge outlines, pinned hero and Continue Watching passed.' /tmp/ftv-populated-result.txt
grep -Fq 'TV film grid duplicate titles hidden; accessible titles and year/rating retained.' /tmp/ftv-populated-result.txt
grep -Fq 'TV category grid verified: 8 columns, 3 fully visible rows, fourth row initially hidden; hardware D-pad scrolled to item 24 and returned.' /tmp/ftv-populated-result.txt
grep -Fq 'TV Listem statistics block begins at least 8dp below measured fixed navbar; stats and D-pad body preserved.' /tmp/ftv-populated-result.txt
grep -Fq 'TV FILMS six physical DOWN moves never bounced upward; physical UP returned to header.' /tmp/ftv-populated-result.txt
grep -Fq 'TV SERIES six physical DOWN moves never bounced upward; physical UP returned to header.' /tmp/ftv-populated-result.txt
grep -Fq 'Populated TV navigation passed: three deep-row/recycled-hero cycles with horizontal navigation.' /tmp/ftv-populated-result.txt
grep -Fq 'Asynchronous bad poster removed; exact surviving neighbors remained navigable.' /tmp/ftv-populated-result.txt
grep -Fq 'Rapid mixed keys did not lock focus; UP recovered the hero.' /tmp/ftv-populated-result.txt
grep -Fq 'Real CENTER opened exact selected card; BACK closed details and recovered remote focus.' /tmp/ftv-populated-result.txt
grep -Fq 'Rendered white focus outlines verified in TOP1000 and deep genre.' /tmp/ftv-populated-result.txt
python3 - <<'PY'
from pathlib import Path
from struct import unpack
for name in ("top1000-focus", "deep-focus", "hero-recovered", "selected-details", "returned-card", "category-8x3"):
    png = Path(f"play-tv-screens/{name}.png").read_bytes()
    assert png.startswith(b"\x89PNG\r\n\x1a\n") and len(png) > 10000, name
    assert unpack(">II", png[16:24]) == (1920, 1080), name
PY
