#!/usr/bin/env bash
# Yayın öncesi açılış kapısı (sahip 2026-12-20). İkisi de geçmezse sürüm yayınlanmaz, TV'ye güncelleme gitmez:
#  1) Gerçek (imzalı) APK, şu an yayındaki sürümün ÜSTÜNE kurulur ve açılır (TV'deki güncellemenin aynısı)
#  2) Aynı kodun hata ayıklanabilir APK'sı 12.000 filmlik dolu IPTV listesiyle açılır (sahibin TV'sindeki gibi)
# Kullanım: smoke-all.sh YENI.apk PAKET ESKI.apk|"" DEBUG.apk|"" LISTE.m3u|""
set -u
NEW="$1"; PKG="$2"; OLD="${3:-}"; DBG="${4:-}"; M3U="${5:-}"
D="$(cd "$(dirname "$0")" && pwd)"
RC=0
bash "$D/launch-smoke.sh" "$NEW" "$PKG" "$OLD" smoke-out/1-guncelleme || RC=1
if [ -n "$DBG" ] && [ -f "$DBG" ]; then
  adb uninstall "$PKG" >/dev/null 2>&1 || true
  INJECT_M3U="$M3U" WAIT1=90 bash "$D/launch-smoke.sh" "$DBG" "$PKG" "" smoke-out/2-dolu-katalog || RC=1
fi
exit $RC
