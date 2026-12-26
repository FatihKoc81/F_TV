#!/usr/bin/env bash
# Açılıştan sonraki ilk iniş, arka arkaya soğuk açılışlarla ve işlemci yükü altında (yavaş TV gibi)
PKG=com.iptvplayer.app; mkdir -p out/kanit
adb install -r out/app.apk && adb install -r out/test.apk || exit 1
adb shell wm size 1920x1080; adb shell wm density 320; sleep 4
for y in $(seq 1 "$YUK"); do (while :; do :; done) & done
for n in $(seq 1 "$TEKRAR"); do
  adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null; adb logcat -c
  adb shell am instrument -w -e mode "$KIP" -e iz 1 $PKG.test/$PKG.DownJumpProbe > out/kanit/$n.txt
  echo "== $n"; grep -vE 'INSTRUMENTATION' out/kanit/$n.txt | cut -c1-700; adb logcat -d -s FTV-afis:* | tail -5
done
kill $(jobs -p) 2>/dev/null
echo "OZET $AD: $(cat out/kanit/*.txt | grep -c 'ZIPLAMA YOK') temiz, $(cat out/kanit/*.txt | grep -c '^SORUN') sorunlu / $TEKRAR"
exit 0
