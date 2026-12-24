#!/usr/bin/env bash
# iki-uygulama.yml: yayındaki sürümün üstüne yeni sürümü kurar, TV kumandasıyla ya da telefonda dener. Ortam: PKG, MODE (tv).
set -euo pipefail
V="$(cat cikti/surum.txt)"
mkdir -p kanit
adb shell wm dismiss-keyguard
if [ "$1" = tv ]; then
  adb shell wm size 1920x1080
  if [ "$MODE" = jump ]; then adb shell wm density 320; else adb shell wm density 240; fi
else
  adb shell wm size 1080x2400; adb shell wm density 420
fi
ac() { adb shell am start -W -n "$PKG/com.iptvplayer.app.MainActivity" | tee "kanit/$1.txt"; grep -Fq 'Status: ok' "kanit/$1.txt"; }
calistir() { adb shell am instrument -w "$@" "$PKG.test/com.iptvplayer.app.TvPopulatedNavigationFixture"; }

adb install cikti/onceki.apk | tee kanit/eski-kurulum.txt
ac eski-acilis
sleep 10
if [ "$1" = tv ] && [ "$MODE" = details ]; then
  # Kıyas: aynı deneme yayındaki sürümde ne diyor (sonucu karara girmez)
  adb shell am force-stop "$PKG"
  adb install cikti/gezinme.apk
  calistir -e details368 1 -e kiyas 1 > kanit/detay-onceki-surum.txt || true
  echo "--- ONCEKI SURUM (kiyas) ---"; tail -25 kanit/detay-onceki-surum.txt; echo "--- KIYAS BITTI ---"
  adb pull "/sdcard/Android/data/$PKG/files/ftv-evidence" kanit/onceki-goruntu || true
  adb shell am force-stop "$PKG"
fi
adb install -r cikti/yeni.apk | tee kanit/guncelleme.txt
grep -Fq Success kanit/guncelleme.txt
adb shell dumpsys package "$PKG" | grep "versionCode=$V"
adb logcat -c

if [ "$1" = telefon ]; then
  for n in 1 2; do
    adb shell am force-stop "$PKG"
    ac "acilis-$n"
    for i in $(seq 1 15); do
      adb shell pidof "$PKG"; sleep 2
      if adb logcat -d | grep -E "ANR in $PKG|Process: $PKG, PID" >/dev/null; then exit 1; fi
    done
    adb logcat -d | grep -F 'ilk kare' > "kanit/ilk-kare-$n.txt"
    adb exec-out screencap -p > "kanit/telefon-$n.png"
  done
  exit 0
fi

adb shell pm list features | grep -F android.software.leanback
ac acilis
sleep 6
adb shell pidof "$PKG"
adb shell am force-stop "$PKG"
if [ "$MODE" = jump ]; then
  adb install -r cikti/zipla.apk
  adb shell am instrument -w -e strict 1 "$PKG.test/com.iptvplayer.app.DownJumpProbe" | tee kanit/sonuc.txt
  grep -Fq 'ZIPLAMA YOK' kanit/sonuc.txt
else
  adb shell cmd connectivity airplane-mode enable
  adb shell svc wifi disable
  adb install -r cikti/gezinme.apk
  case "$MODE" in
    focused) a=(-e focused365 1) ;; edge) a=(-e edge367 1) ;; pin) a=(-e ibrahim367 1) ;; details) a=(-e details368 1) ;; *) a=(-e broad366 1) ;;
  esac
  calistir "${a[@]}" | tee kanit/sonuc.txt
  adb pull "/sdcard/Android/data/$PKG/files/ftv-evidence" kanit/goruntu || true
  var() { grep -Fq "$1" kanit/sonuc.txt || { echo "EKSIK: $1"; exit 1; }; }
  var 'Personal HTTP and HTTPS account encoding; synthetic local HTTP Xtream authentication and catalog passed.'
  case "$MODE" in
    details) var 'DETAY KAYMADI'; var 'Detay sayfasi denemesi bitti.' ;;
    pin) var 'IBRAHIM actual HOME: absent title no fabrication, exact existing series first once'; var 'IBRAHIM pin UI passed.' ;;
    edge) var 'One RIGHT from actual last genre film focused its own Tümünü Gör header'; var 'Exact candidate sixteen-card row edges verified.' ;;
    focused)
      var 'TV logo physical short CENTER opened Home, held CENTER opened Settings without Home.'
      var 'Continue Watching newest series episode only; unrelated tile and actual stored resume positions preserved.'
      var 'Focused exact-source Test365 checks passed.'
      var 'Authorized synthetic MP4 actually played; explicit 401 displayed and never retried'
      var 'Persisted M3U B remote CENTER opened correct list' ;;
    *)
      for m in 'Eight equal visible cards, numbered 1–20' 'TV movie catalogue verified: exact 8x3, symmetric measured gaps' 'TV category grid verified: 8 columns, 3 fully visible rows' 'TV FILMS six physical DOWN moves never bounced upward' 'TV SERIES six physical DOWN moves never bounced upward' 'IPTV-only series DOWN and held DOWN never returned to earlier row' 'Populated TV navigation passed'; do var "$m"; done ;;
  esac
fi
adb logcat -d -b crash > kanit/cokme.txt
! grep -F "Process: $PKG," kanit/cokme.txt
