#!/usr/bin/env bash
# Hata ayıklanabilir (debug) APK'ya büyük IPTV listesini yerleştirir: sahibin TV'sindeki gibi dolu katalogla açılış.
# Kullanım: smoke-inject.sh PAKET liste.m3u
set -eu
PKG="$1"; M3U="$2"; ID="smoke-test-list"
adb push "$M3U" /data/local/tmp/smoke.m3u >/dev/null
adb shell am force-stop "$PKG" || true
adb shell run-as "$PKG" mkdir -p files/playlists shared_prefs
adb shell "run-as $PKG sh -c 'cat /data/local/tmp/smoke.m3u > files/playlists/$ID.m3u'"
NOW=$(date +%s)000
COUNT=$(grep -c '^#EXTINF' "$M3U")
JSON="[{&quot;id&quot;:&quot;$ID&quot;,&quot;name&quot;:&quot;Test listesi&quot;,&quot;source&quot;:&quot;http://10.0.2.2:8099/liste.m3u&quot;,&quot;updatedAt&quot;:$NOW,&quot;count&quot;:$COUNT}]"
printf '%s\n' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>" "<map>" "    <string name=\"playlists\">$JSON</string>" "</map>" > /tmp/iptv.xml
adb push /tmp/iptv.xml /data/local/tmp/iptv.xml >/dev/null
adb shell "run-as $PKG sh -c 'cat /data/local/tmp/iptv.xml > shared_prefs/iptv.xml'"
echo "[açılış-testi] $COUNT girişli IPTV listesi yerleştirildi"
