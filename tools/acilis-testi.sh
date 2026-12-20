#!/usr/bin/env bash
# Açılış testi (sahip 2026-12-20: "güncelledim açılmıyor, bir daha asla olmasın"): APK emülatörde TV boyutunda açılır,
# 75 sn beklenir, kumanda tuşlarına basılır; çökme, donma (ANR) ya da uygulamanın kendi hata ekranı varsa test düşer.
set -u
PKG="${PKG:-com.iptvplayer.app}"
APK="${NEW_APK:-$(ls app/build/outputs/apk/*/debug/*.apk | head -1)}"
mkdir -p acilis
adb shell wm size 1920x1080
adb shell wm density 240
# Güncelleme denemesi: önce eski sürüm kurulup açılır (veriler oluşur), sonra yenisi üstüne kurulur
if [ -n "${OLD_APK:-}" ]; then
  adb install "$OLD_APK" || { echo "Eski sürüm kurulamadı"; exit 1; }
  adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 70
  for k in 20 22 22 21 19; do adb shell input keyevent $k; sleep 2; done
  adb exec-out screencap -p > acilis/0-eski.png || true
  adb shell am force-stop "$PKG"
fi
adb install -r "$APK" || { echo "Kurulamadı"; exit 1; }
adb logcat -c
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || adb shell am start -n "$PKG/com.iptvplayer.app.MainActivity"
sleep 75
adb exec-out screencap -p > acilis/1-acilis.png || true
for k in 20 20 22 22 22 21 19 19 23; do adb shell input keyevent $k; sleep 2; done
sleep 10
adb shell input keyevent 4; sleep 3
adb exec-out screencap -p > acilis/2-gezinme.png || true
adb logcat -d > acilis/logcat.txt
adb shell run-as "$PKG" cat shared_prefs/crash.xml > acilis/crash.xml 2>/dev/null || true
FAIL=0
if ! adb shell pidof "$PKG" >/dev/null; then echo "HATA: uygulama çalışmıyor (kapandı)"; FAIL=1; fi
if grep -q "FATAL EXCEPTION" acilis/logcat.txt; then echo "HATA: çökme"; grep -A40 "FATAL EXCEPTION" acilis/logcat.txt | head -80; FAIL=1; fi
if grep -q "ANR in $PKG" acilis/logcat.txt; then echo "HATA: donma (ANR)"; grep -A20 "ANR in" acilis/logcat.txt | head -40; FAIL=1; fi
if grep -q 'name="last"\|name="boot"' acilis/crash.xml 2>/dev/null; then echo "HATA: uygulamanın hata kaydı var"; cat acilis/crash.xml | head -60; FAIL=1; fi
grep -E "FTV-acilis" acilis/logcat.txt | tail -5
[ $FAIL = 0 ] && echo "AÇILIŞ TESTİ GEÇTİ"
exit $FAIL
