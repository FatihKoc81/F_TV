#!/usr/bin/env bash
set -euo pipefail
: "${F_TV_PLAY_UPLOAD_P12_B64:?missing encrypted upload key}"
: "${F_TV_PLAY_UPLOAD_PASSWORD:?missing encrypted upload key password}"
: "${FTV_UPLOAD_CERT_SHA256:?missing pinned Play upload certificate}"
in="${1:?unsigned AAB path}"
out="${2:?new signed AAB path}"
[[ -f "$in" && ! -e "$out" && "$in" != "$out" ]]
pin="$(printf '%s' "$FTV_UPLOAD_CERT_SHA256" | tr -d ':' | tr '[:lower:]' '[:upper:]')"
[[ "$pin" =~ ^[A-F0-9]{64}$ ]]
umask 077
tmp="$(mktemp -d)"
trap 'rm -rf -- "$tmp"' EXIT
printf '%s' "$F_TV_PLAY_UPLOAD_P12_B64" | base64 --decode > "$tmp/upload.p12"
unset F_TV_PLAY_UPLOAD_P12_B64
cat > "$tmp/SelectSigner.java" <<'JAVA'
import java.nio.file.*;
import java.security.*;
import java.util.*;
class SelectSigner {
  public static void main(String[] args) throws Exception {
    var store = KeyStore.getInstance("PKCS12");
    try (var input = Files.newInputStream(Path.of(args[0]))) {
      store.load(input, System.getenv("F_TV_PLAY_UPLOAD_PASSWORD").toCharArray());
    }
    String alias = null;
    for (String candidate : Collections.list(store.aliases())) {
      if (!store.isKeyEntry(candidate) || store.getCertificate(candidate) == null) continue;
      if (alias != null) throw new IllegalStateException("More than one upload signer found");
      alias = candidate;
    }
    if (alias == null) throw new IllegalStateException("No upload signer found");
    byte[] digest = MessageDigest.getInstance("SHA-256").digest(store.getCertificate(alias).getEncoded());
    String fingerprint = HexFormat.of().withUpperCase().formatHex(digest);
    if (!fingerprint.equals(args[1])) throw new IllegalStateException("Upload certificate does not match the Play pin");
    System.out.print(alias);
  }
}
JAVA
alias="$(java "$tmp/SelectSigner.java" "$tmp/upload.p12" "$pin")"
jarsigner -keystore "$tmp/upload.p12" -storetype PKCS12 \
  -storepass:env F_TV_PLAY_UPLOAD_PASSWORD -keypass:env F_TV_PLAY_UPLOAD_PASSWORD \
  -signedjar "$tmp/signed.aab" "$in" "$alias" > "$tmp/sign.log" 2>&1 || {
    printf '%s\n' 'AAB signing failed' >&2
    exit 1
  }
unset F_TV_PLAY_UPLOAD_PASSWORD
LC_ALL=C jarsigner -J-Duser.language=en -verify "$tmp/signed.aab" > "$tmp/verify.log"
grep -Fxq 'jar verified.' "$tmp/verify.log"
fingerprint="$(keytool -J-Duser.language=en -printcert -jarfile "$tmp/signed.aab" |
  awk '/SHA256:/ && !found {gsub(/:/,"",$2); print toupper($2); found=1}')"
[[ "$fingerprint" == "$pin" ]]
cp "$tmp/signed.aab" "$out"
sha256sum "$out"
