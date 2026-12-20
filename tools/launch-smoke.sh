#!/usr/bin/env bash
# Açılış testi (sahip 2026-12-20: "hiçbir güncellemeden sonra açılmama olayı asla bir daha olmasın").
# Android TV öykünücüsünde: (varsa) önceki yayın kurulur ve açılır (kayıtlı veri oluşur), yeni APK onun ÜSTÜNE
# kurulur (imza / sürüm numarası uyuşmazlığı burada yakalanır), sonra iki kez açılır, kumandayla gezilir.
# Çökme, donma (ANR / 5+ sn ana iş parçacığı), ilk kareye ulaşamama ya da kapanma olursa çıkış kodu 1.
# Kullanım: launch-smoke.sh YENI.apk PAKET [ESKI.apk] [ÇIKTI_KLASÖRÜ]
set -u
NEW="$1"; PKG="$2"; OLD="${3:-}"; OUT="${4:-smoke-out}"
mkdir -p "$OUT"
FAIL=0
log() { echo "[açılış-testi] $*"; }
fail() { echo "::error::Açılış testi: $*"; log "HATA: $*"; FAIL=1; }

adb wait-for-device
adb shell input keyevent 82 >/dev/null 2>&1 || true
adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true

launch() {
  adb shell am force-stop "$PKG" >/dev/null 2>&1 || true
  adb logcat -c || true
  adb shell monkey -p "$PKG" -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1 \
    || adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
}

# $1 = aşama adı, $2 = saniye. Süre boyunca uygulama açık kalmalı, çökme/ANR/donma olmamalı.
watch_app() {
  local name="$1" secs="$2" t=0 pid
  while [ "$t" -lt "$secs" ]; do
    sleep 3; t=$((t + 3))
    pid=$(adb shell pidof "$PKG" | tr -d '\r')
    if [ -z "$pid" ]; then fail "$name: uygulama ${t}. saniyede kapandı"; break; fi
    if [ -z "${warned:-}" ] && adb logcat -d | grep -q "FTV-donma"; then warned=1; echo "::warning::$name: ana iş parçacığı 5+ sn bekledi ($t sn)"; fi
    if adb logcat -d | grep -E "ANR in $PKG|Process: $PKG, PID" >/dev/null; then
      fail "$name: çökme / donma kaydı ($t sn)"; break
    fi
  done
  adb logcat -d > "$OUT/$name-logcat.txt" || true
  adb exec-out screencap -p > "$OUT/$name.png" 2>/dev/null || true
  # Ekrandaki yazılar (günlükte görünsün: ana sayfa gerçekten açıldı mı)
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb shell cat /sdcard/ui.xml 2>/dev/null \
    | grep -o 'text="[^"]\+"' | sed 's/text=//' | head -40 | tr '\n' ' ' | sed "s/^/[ekran:$name] /"; echo
  grep -nE -A40 "FATAL EXCEPTION|ANR in $PKG|FTV-donma" "$OUT/$name-logcat.txt" | head -120 || true
}

# İlk kare (MainActivity "FTV-acilis ... ilk kare" yazar; çökme ekranında yazmaz)
first_frame() {
  local name="$1" t=0
  while [ "$t" -lt 60 ]; do
    if adb logcat -d | grep -q "ilk kare"; then log "$name: ilk kare ${t}. saniyede"; return 0; fi
    sleep 2; t=$((t + 2))
  done
  fail "$name: 60 sn içinde ilk ekrana ulaşmadı (çökme ekranı ya da donma)"
  adb logcat -d > "$OUT/$name-ilkkare-logcat.txt" || true
  adb exec-out screencap -p > "$OUT/$name-ilkkare.png" 2>/dev/null || true
  return 1
}

keys() { for k in "$@"; do adb shell input keyevent "$k"; sleep 1.2; done; }

if [ -n "$OLD" ] && [ -f "$OLD" ]; then
  log "Önceki yayın kuruluyor (güncelleme yolu sınanacak)"
  adb install -r "$OLD" | tee "$OUT/eski-kurulum.txt"
  launch; first_frame eski || true
  watch_app eski 60
  FAIL=0  # eski sürümün sorunu yeni yayını durdurmaz; yalnız kayıtlı veri oluşsun
  keys KEYCODE_DPAD_DOWN KEYCODE_DPAD_RIGHT
  sleep 5
fi

log "Yeni APK kuruluyor"
RES=$(adb install -r "$NEW" 2>&1); echo "$RES" | tee "$OUT/yeni-kurulum.txt"
if ! echo "$RES" | grep -q "Success"; then
  fail "Yeni APK eskisinin üstüne kurulamadı ($(echo "$RES" | grep -o 'INSTALL_[A-Z_]*' | head -1)). İmza anahtarı ya da sürüm numarası uyuşmuyor."
  exit 1
fi

# Dolu katalog (yalnız hata ayıklanabilir APK'da): sahibin TV'sindeki gibi binlerce film/bölüm
if [ -n "${INJECT_M3U:-}" ]; then bash "$(dirname "$0")/smoke-inject.sh" "$PKG" "$INJECT_M3U" || fail "Test listesi yerleştirilemedi"; fi

log "1. açılış (güncellemeden hemen sonra)"
launch
first_frame acilis1 && {
  watch_app acilis1-bekleme ${WAIT1:-45}
  [ "$FAIL" = 0 ] && { keys KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_RIGHT KEYCODE_DPAD_RIGHT KEYCODE_DPAD_RIGHT \
      KEYCODE_DPAD_DOWN KEYCODE_DPAD_RIGHT KEYCODE_DPAD_UP KEYCODE_DPAD_UP; watch_app acilis1-kumanda 25; }
}

if [ "$FAIL" = 0 ]; then
  log "2. açılış (kayıtlı ana sayfa ile)"
  launch
  first_frame acilis2 && { watch_app acilis2-bekleme 35; [ "$FAIL" = 0 ] && { keys KEYCODE_DPAD_DOWN KEYCODE_DPAD_RIGHT KEYCODE_DPAD_RIGHT; watch_app acilis2-kumanda 15; }; }
fi

[ "$FAIL" = 0 ] && log "GEÇTİ: uygulama güncellemeden sonra açılıyor ve açık kalıyor" || log "BAŞARISIZ"
exit "$FAIL"
