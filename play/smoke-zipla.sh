#!/usr/bin/env bash
# Play sürümünde kumandayla aşağı inerken sayfa geri zıplıyor mu, ana sayfa görüntüsü nasıl (DownJumpProbe). HTTP ile giriş ve yayın çalışıyor mu
# (HttpLoginProbe). Ebeveyn denetimi şifresi (PinProbe). Kullanım: smoke-zipla.sh zipla|goruntu|http|sifre
set -u
PROBE=DownJumpProbe; [ "$1" = http ] && PROBE=HttpLoginProbe; [ "$1" = sifre ] && PROBE=PinProbe
PKG=com.fatihkoc.ftvplayer; T="$PKG.test/com.iptvplayer.app.$PROBE"; OUT=play-tv-screens; RC=0
mkdir -p "$OUT"
adb shell wm dismiss-keyguard
adb install -r play/build/outputs/apk/debug/*.apk && adb install -r "play/build/outputs/apk/probe/$PROBE.apk" || exit 1
fresh() { adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null; }
pull() { adb pull "/sdcard/Android/data/$PKG/files/ftv-evidence/." "$OUT/" </dev/null || true; }
if [ "$1" = zipla ]; then
  adb shell wm size 1920x1080; adb shell wm density 320; sleep 4; fresh
  adb shell am instrument -w -e strict 1 $T | tee "$OUT/zipla.txt"
  pull
  grep -q 'ZIPLAMA YOK' "$OUT/zipla.txt" || { echo "ZIPLAMA TESTİ GEÇMEDİ"; RC=1; }
elif [ "$1" = sifre ]; then
  # Telefon: gerçek klavyenin İleri/Bitti tuşu ve dokunma; TV: kumanda okları
  while read -r ad boyut yogunluk kumanda; do
    adb shell wm size "$boyut" </dev/null; adb shell wm density "$yogunluk" </dev/null; sleep 4; fresh </dev/null
    adb shell am instrument -w -e suffix "-$ad" -e kumanda "$kumanda" $T </dev/null | tee "$OUT/sifre-$ad.txt"
    pull </dev/null
    grep -q 'SIFRE DENEMESI TAMAM' "$OUT/sifre-$ad.txt" || { echo "ŞİFRE TESTİ GEÇMEDİ ($ad)"; RC=1; }
  done <<L
$2
L
elif [ "$1" = http ]; then
  while read -r ad boyut yogunluk; do
    adb shell wm size "$boyut" </dev/null; adb shell wm density "$yogunluk" </dev/null; sleep 4; fresh </dev/null
    ADLAR=bilinen; [ "$ad" = tv-genis ] && ADLAR=bilinmeyen
    YALIN=0; [ "$ad" = telefon-dik ] && YALIN=1
    adb shell am instrument -w -e suffix "-$ad" -e adlar $ADLAR -e yalin $YALIN $T </dev/null | tee "$OUT/http-$ad.txt"
    pull </dev/null
    grep -q 'HTTP DENEMESI TAMAM' "$OUT/http-$ad.txt" || { echo "HTTP TESTİ GEÇMEDİ ($ad)"; RC=1; }
    adb shell am force-stop $PKG </dev/null
    adb shell am instrument -w -e mode yeniden -e suffix "-$ad" $T </dev/null | tee -a "$OUT/http-$ad.txt"
    pull </dev/null
    grep -q 'IKINCI ACILIS TAMAM' "$OUT/http-$ad.txt" || { echo "İKİNCİ AÇILIŞ GEÇMEDİ ($ad)"; RC=1; }
  done <<'L'
tv 1920x1080 320
tv-genis 1920x1080 240
telefon-dik 1080x2400 420
L
else
  while read -r ad boyut yogunluk; do
    adb shell wm size "$boyut" </dev/null; adb shell wm density "$yogunluk" </dev/null; sleep 4; fresh </dev/null
    adb shell am instrument -w -e mode home -e suffix "-$ad" $T </dev/null | tee "$OUT/goruntu-$ad.txt"
    pull </dev/null
    grep -q 'GORUNTU TAMAM' "$OUT/goruntu-$ad.txt" || RC=1
  done <<'L'
tv 1920x1080 320
tv-genis 1920x1080 240
telefon-yatay 2400x1080 420
telefon-dik 1080x2400 420
L
fi
exit $RC
