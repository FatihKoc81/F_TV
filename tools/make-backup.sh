#!/usr/bin/env bash
# Tam yedek: kaynak kod + git geçmişi + APK + Colab not defteri -> IPTV-Player-yedek-<sürüm>.zip
# Kullanım: tools/make-backup.sh <surum>   (ör. 13)
set -euo pipefail
N="$1"
cd "$(dirname "$0")/.."
OUT="$PWD/IPTV-Player-yedek-1.0.$N.zip"
TMP=$(mktemp -d)
mkdir -p "$TMP/IPTV-Player-yedek"
git archive --format=tar HEAD | tar -x -C "$TMP/IPTV-Player-yedek"
git bundle create "$TMP/IPTV-Player-yedek/_git-gecmisi.bundle" --all 2>/dev/null
[ -f IPTV-Player.apk ] && cp IPTV-Player.apk "$TMP/IPTV-Player-yedek/IPTV-Player-1.0.$N.apk"
cat > "$TMP/IPTV-Player-yedek/YEDEK-OKU.txt" <<TXT
IPTV Player yedeği — sürüm 1.0.$N

- IPTV-Player-1.0.$N.apk : telefona / Android TV'ye kurulacak uygulama
- server/F-STUDIO-IPTV.ipynb : dublaj için Google Colab not defteri
- _git-gecmisi.bundle : tüm git geçmişi. Geri yüklemek için:  git clone _git-gecmisi.bundle iptv-player
- Kaynak kodu derlemek için:  ./gradlew assembleFtvRelease assembleIbrahimRelease
- Güncellemeler: https://github.com/FatihKoc81/F_TV/releases
TXT
rm -f "$OUT"
(cd "$TMP" && zip -qr "$OUT" IPTV-Player-yedek)
rm -rf "$TMP"
echo "$OUT"
