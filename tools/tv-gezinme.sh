#!/usr/bin/env bash
# TV kumanda testi (.github/workflows/tv-gezinme.yml): ana sayfa görüntüleri (TV ve telefon oranı), zıplama ölçümü
# ya da tam gezinme testi; "once" eski kodla görüntü + ölçüm. Kullanım: tv-gezinme.sh once|goruntu|zipla|gezinme|kiyas
set -u
HAL="$1"; PKG=com.iptvplayer.app; T="$PKG.test"; OUT=out/kanit; RC=0
mkdir -p "$OUT"
# Yalnız gezinme testi ağsız: resim yükleyici çevrimdışıyken ölçümün yerel afiş sunucusuna da gitmez
[ "$HAL" = gezinme ] && { adb shell cmd connectivity airplane-mode enable; adb shell svc wifi disable; }
adb shell wm dismiss-keyguard
pull() { for f in $(adb shell run-as $PKG ls cache 2>/dev/null | tr -d '\r' | grep '^ftv-fixture-'); do adb exec-out run-as $PKG cat "cache/$f" > "$OUT/$f"; done; }
fresh() { adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null; }
adb install -r out/app.apk && adb install -r out/test.apk || exit 1
shots() { # ad boyut yoğunluk
  adb shell wm size "$2"; adb shell wm density "$3"; sleep 4; fresh
  adb shell am instrument -w -e mode home -e suffix "-$1" $T/$PKG.DownJumpProbe | tee "$OUT/goruntu-$1.txt"
  pull
}
jump() { # strict
  adb shell wm size 1920x1080; adb shell wm density 320; sleep 4; fresh
  adb shell am instrument -w -e strict "$1" $T/$PKG.DownJumpProbe | tee "$OUT/zipla.txt"
  pull
}
case "$HAL" in
  once) shots tv 1920x1080 320; jump 0 ;;
  goruntu)
    shots tv 1920x1080 320; shots tv-genis 1920x1080 240
    shots telefon-yatay 2400x1080 420; shots telefon-dik 1080x2400 420
    for f in "$OUT"/goruntu-*.txt; do grep -q 'GORUNTU TAMAM' "$f" || RC=1; done ;;
  zipla) jump 1; grep -q 'ZIPLAMA YOK' "$OUT/zipla.txt" || { echo "ZIPLAMA TESTİ GEÇMEDİ"; RC=1; } ;;
  kiyas) # eski ve yeni kod aynı makinede, dönüşümlü
    adb shell wm size 1920x1080; adb shell wm density 320
    for tur in 1 2 3; do for k in eski yeni; do
      adb uninstall $T >/dev/null; adb uninstall $PKG >/dev/null; adb install -r out/$k-app.apk >/dev/null; adb install -r out/$k-test.apk >/dev/null
      echo "== $k $tur" | tee -a "$OUT/kiyas.txt"
      adb shell am instrument -w -e mode perf $T/$PKG.DownJumpProbe | tee -a "$OUT/kiyas.txt"
    done; done ;;
  gezinme)
    adb shell wm size 1920x1080
    for d in 320 240; do
      adb shell wm density $d; sleep 4; fresh
      adb shell am instrument -w $T/$PKG.TvPopulatedNavigationFixture | tee "$OUT/gezinme-$d.txt"
      pull
      grep -q 'Populated TV navigation passed' "$OUT/gezinme-$d.txt" || { echo "GEZİNME TESTİ GEÇMEDİ ($d)"; RC=1; }
    done ;;
esac
exit $RC
