#!/usr/bin/env bash
# TV kumanda testi (.github/workflows/tv-gezinme.yml): önce ana sayfa görüntüleri (TV ve telefon oranı), sonra zıplama ölçümü,
# en son tam gezinme testi. Kullanım: tv-gezinme.sh once|sonra
set -u
HAL="$1"; PKG=com.iptvplayer.app; T="$PKG.test"; OUT=out/kanit; RC=0
mkdir -p "$OUT"
adb shell cmd connectivity airplane-mode enable; adb shell svc wifi disable
adb shell wm dismiss-keyguard
pull() { for f in $(adb shell run-as $PKG ls cache 2>/dev/null | tr -d '\r' | grep '^ftv-fixture-'); do adb exec-out run-as $PKG cat "cache/$f" > "$OUT/$f"; done; }
fresh() { adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null; }
adb install -r out/app.apk && adb install -r out/zipla.apk || exit 1
shots() { # ad boyut yoğunluk
  adb shell wm size "$2"; adb shell wm density "$3"; sleep 4; fresh
  adb shell am instrument -w -e mode home -e suffix "-$1" $T/$PKG.DownJumpProbe | tee "$OUT/goruntu-$1.txt"
  pull
}
shots tv 1920x1080 320
if [ "$HAL" = sonra ]; then
  shots tv-genis 1920x1080 240
  shots telefon-yatay 2400x1080 420
  shots telefon-dik 1080x2400 420
fi
adb shell wm size 1920x1080; adb shell wm density 320; sleep 4; fresh
adb shell am instrument -w -e strict "$([ "$HAL" = sonra ] && echo 1 || echo 0)" $T/$PKG.DownJumpProbe | tee "$OUT/zipla.txt"
pull
if [ "$HAL" = sonra ]; then
  grep -q 'ZIPLAMA YOK' "$OUT/zipla.txt" || { echo "ZIPLAMA TESTİ GEÇMEDİ"; RC=1; }
  adb install -r out/gezinme.apk || exit 1
  for d in 320 240; do
    adb shell wm density $d; sleep 4; fresh
    adb shell am instrument -w $T/$PKG.TvPopulatedNavigationFixture | tee "$OUT/gezinme-$d.txt"
    pull
    grep -q 'Populated TV navigation passed' "$OUT/gezinme-$d.txt" || { echo "GEZİNME TESTİ GEÇMEDİ ($d)"; RC=1; }
  done
fi
exit $RC
