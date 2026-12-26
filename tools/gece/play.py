"""Play'deki F TV: Google'ın topladığı çökme ve donmaları okur, yeni paketi kapalı teste yükler. İkisi de sahibin Play Console'da
davet ettiği tek hizmet hesabıyla çalışır (GitHub gizli değişkeni PLAY_HIZMET_HESABI). Uygulamaya rapor kodu eklenmez, bu yüzden
Play'deki Veri güvenliği beyanı değişmez. Anahtar yoksa hiçbir şey yapılmaz; anahtar hiçbir yere yazılmaz."""
import base64
import datetime as dt
import json
import os
import re
import subprocess
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request

PAKET = "com.fatihkoc.ftvplayer"
RAPOR = "https://playdeveloperreporting.googleapis.com/v1beta1/apps/" + PAKET
YAYIN = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/" + PAKET
YUKLE = "https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/" + PAKET


class PlayHata(Exception):
    """Mesajı kısa ve gizli bilgisizdir; özete yazılabilir."""


def hesap():
    ham = os.environ.get("PLAY_HIZMET_HESABI", "").strip()
    if not ham:
        return None
    try:
        h = json.loads(ham)
        assert h["type"] == "service_account" and h["client_email"].endswith(".gserviceaccount.com") and "PRIVATE KEY" in h["private_key"]
        return h
    except (ValueError, KeyError, AssertionError, TypeError):
        raise PlayHata("Google izin dosyası eksik ya da yanlış yapıştırılmış")


def b64(v):
    return base64.urlsafe_b64encode(v if isinstance(v, bytes) else json.dumps(v).encode()).rstrip(b"=").decode()


def istek(yontem, url, jeton=None, veri=None, tur="application/json", sure=120):
    g = veri if isinstance(veri, bytes) or veri is None else json.dumps(veri).encode()
    r = urllib.request.Request(url, data=g, method=yontem, headers={**({"Authorization": "Bearer " + jeton} if jeton else {}), **({"Content-Type": tur} if g is not None else {})})
    try:
        with urllib.request.urlopen(r, timeout=sure) as c:
            t = c.read()
            return json.loads(t) if t else {}
    except urllib.error.HTTPError as e:
        try:
            ileti = json.loads(e.read())["error"]["message"]
        except Exception:
            ileti = ""
        raise PlayHata(f"Google {e.code}: {re.sub(r'https?:[^ ]+|[^ ]+@[^ ]+', '', ileti)[:160]}".strip(": "))
    except (urllib.error.URLError, TimeoutError):
        raise PlayHata("Google'a ulaşılamadı")


def jeton(h, kapsam):
    t = int(time.time())
    govde = b64({"alg": "RS256", "typ": "JWT"}) + "." + b64({"iss": h["client_email"], "scope": "https://www.googleapis.com/auth/" + kapsam, "aud": "https://oauth2.googleapis.com/token", "iat": t, "exp": t + 1800})
    with tempfile.NamedTemporaryFile("w", suffix=".pem") as f:  # yalnız bu kullanıcı okur (0600), hemen silinir
        f.write(h["private_key"]); f.flush()
        r = subprocess.run(["openssl", "dgst", "-sha256", "-sign", f.name], input=govde.encode(), capture_output=True)
    if r.returncode:
        raise PlayHata("Google izin dosyasındaki anahtar okunamadı")
    v = urllib.parse.urlencode({"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": govde + "." + b64(r.stdout)}).encode()
    return istek("POST", "https://oauth2.googleapis.com/token", veri=v, tur="application/x-www-form-urlencoded")["access_token"]


def cevir(kayit):
    """Google'ın hata kaydını F TV rapor biçimine çevirir."""
    kod = str(kayit.get("appVersion", {}).get("versionCode", ""))
    return {"app": "play", "v": "1.0." + kod if kod.isdigit() else "", "kind": {"CRASH": "cokme", "APPLICATION_NOT_RESPONDING": "donma", "ANR": "donma"}.get(kayit.get("type"), ""),
            "trace": str(kayit.get("reportText", ""))[:60000], "got": str(kayit.get("eventTime", "")), "device": "play"}


def hatalar(h, gun=14, simdi=None):
    """Son günlerin çökme ve donma kayıtları. Google bunları birkaç saat ile bir gün arası gecikmeyle verir."""
    j = jeton(h, "playdeveloperreporting")
    son = (simdi or dt.datetime.now(dt.timezone.utc)).replace(minute=0, second=0, microsecond=0)
    ilk, out = son - dt.timedelta(days=gun), []
    def an(on, t):
        return {f"interval.{on}.{a}": getattr(t, b) for a, b in (("year", "year"), ("month", "month"), ("day", "day"), ("hours", "hour"))} | {f"interval.{on}.timeZone.id": "UTC"}
    q = {**an("startTime", ilk), **an("endTime", son), "pageSize": 100}
    for _ in range(5):
        v = istek("GET", RAPOR + "/errorReports:search?" + urllib.parse.urlencode(q), j)
        out += [cevir(k) for k in v.get("errorReports", [])]
        if not v.get("nextPageToken"):
            break
        q["pageToken"] = v["nextPageToken"]
    return out


def kanal_sec(kanallar, istenen=""):
    """Kapalı test kanalı: en yeni sürümü taşıyan, üretim ve dahili test olmayan kanal. Dönüş: (ad, canlı sürüm kodu, not dilleri)."""
    aday = []
    for k in kanallar:
        ad = k.get("track", "")
        if (istenen and ad != istenen) or ad in ("production", "internal") or ":" in ad:
            continue
        for s in k.get("releases", []):
            if s.get("status") in ("completed", "inProgress") and s.get("versionCodes"):
                aday.append((max(map(int, s["versionCodes"])), ad, [n["language"] for n in s.get("releaseNotes", []) if n.get("language")]))
    if not aday:
        raise PlayHata("Play'de yayında olan bir kapalı test sürümü bulunamadı")
    kod, ad, diller = max(aday)
    return ad, kod, diller


def _duzen(j):
    return istek("POST", YAYIN + "/edits", j, {})["id"]


def canli(h):
    """Şu an kapalı testte yayında olan sürüm kodu ve Play'deki en büyük kod."""
    j = jeton(h, "androidpublisher"); d = _duzen(j)
    try:
        kanallar = istek("GET", f"{YAYIN}/edits/{d}/tracks", j).get("tracks", [])
        paketler = istek("GET", f"{YAYIN}/edits/{d}/bundles", j).get("bundles", [])
        _, kod, _ = kanal_sec(kanallar, os.environ.get("PLAY_KANAL", ""))
        return kod, max([kod] + [int(p["versionCode"]) for p in paketler])
    finally:
        try:
            istek("DELETE", f"{YAYIN}/edits/{d}", j)
        except PlayHata:
            pass


def yayinla(h, aab, kod, notlar="Hata düzeltmeleri."):
    """Paketi kapalı test kanalına koyar. Google incelemesi bundan sonra başlar. Dönüş: kısa sonuç."""
    j = jeton(h, "androidpublisher"); d = _duzen(j)
    kanallar = istek("GET", f"{YAYIN}/edits/{d}/tracks", j).get("tracks", [])
    ad, eski, diller = kanal_sec(kanallar, os.environ.get("PLAY_KANAL", ""))
    if kod <= eski:
        raise PlayHata(f"Play'de daha yeni bir sürüm var ({eski})")
    with open(aab, "rb") as f:
        v = istek("POST", f"{YUKLE}/edits/{d}/bundles?uploadType=media", j, f.read(), "application/octet-stream", 600)
    if int(v.get("versionCode", 0)) != kod:
        raise PlayHata("Google yüklenen paketi başka bir sürüm olarak gördü")
    surum = {"versionCodes": [str(kod)], "status": "completed", "releaseNotes": [{"language": x, "text": notlar if x.startswith("tr") else "Bug fixes."} for x in diller]}
    istek("PUT", f"{YAYIN}/edits/{d}/tracks/{urllib.parse.quote(ad)}", j, {"track": ad, "releases": [surum]})
    try:
        istek("POST", f"{YAYIN}/edits/{d}:commit", j)
        return "incelemeye gönderildi"
    except PlayHata as e:
        if "changesNotSentForReview" not in str(e):
            raise
        istek("POST", f"{YAYIN}/edits/{d}:commit?changesNotSentForReview=true", j)
        return "yüklendi, Play Console'da incelemeye göndermen gerekiyor"
