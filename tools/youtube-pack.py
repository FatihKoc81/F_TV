#!/usr/bin/env python3
"""YouTube'daki resmi (lisanslı) tam filmleri bulup youtube.json üretir. Telefonda Termux'ta çalışır.

Kullanım (Termux):
    YT_KEY=AIza...  python youtube-pack.py
Anahtar yalnızca bu telefonda kullanılır; çıktı dosyasında anahtar yoktur.
Günlük YouTube kotası ~10.000 birim; bu betik ~6.000 birim harcar (günde bir kez çalıştırılabilir).
"""
import json, os, re, sys, time, urllib.parse, urllib.request

KEY = os.environ.get("YT_KEY", "").strip()
if not KEY.startswith("AIza"):
    sys.exit("YT_KEY ayarlı değil. Örnek:  YT_KEY=AIza...  python youtube-pack.py")

API = "https://www.googleapis.com/youtube/v3/"
# (arama, tür) — Türkçe tam film aramaları
QUERIES = [
    ("türk filmi full hd tek parça", "Türk Filmleri"), ("yerli film full izle", "Türk Filmleri"),
    ("komedi filmi full hd türk", "Komedi"), ("türk komedi filmi tek parça", "Komedi"),
    ("dram filmi full hd türk", "Dram"), ("aile filmi full hd türk", "Aile"),
    ("aksiyon filmi full hd türkçe", "Aksiyon"), ("türkçe dublaj aksiyon filmi full", "Aksiyon"),
    ("gerilim filmi full hd türkçe", "Gerilim"), ("korku filmi full hd türkçe", "Korku"),
    ("romantik film full hd türk", "Romantik"), ("yeşilçam filmi full hd", "Yeşilçam"),
    ("kemal sunal filmi full", "Yeşilçam"), ("türkçe dublaj film full hd", "Dublajlı Filmler"),
    ("animasyon filmi türkçe full", "Animasyon"), ("çocuk filmi türkçe full hd", "Çocuk"),
    ("belgesel film türkçe full", "Belgesel"), ("savaş filmi full hd türk", "Savaş"),
    ("tarihi film full hd türk", "Tarih"), ("bilim kurgu filmi türkçe dublaj full", "Bilim Kurgu"),
]
PAGES = 3  # her arama için 3 sayfa x 50 sonuç (arama başına 100 birim/sayfa)


def call(endpoint, **params):
    params["key"] = KEY
    url = API + endpoint + "?" + urllib.parse.urlencode(params)
    for i in range(4):
        try:
            with urllib.request.urlopen(url, timeout=30) as r:
                return json.loads(r.read())
        except urllib.error.HTTPError as e:
            body = e.read().decode(errors="replace")
            if "quotaExceeded" in body:
                print("\n⚠️  Günlük YouTube kotası doldu; bulunanlarla devam ediliyor.")
                return None
            if e.code in (400, 403):
                sys.exit("YouTube hata verdi (anahtar yanlış ya da API açık değil):\n" + body[:400])
            time.sleep(2 + i * 2)
        except Exception:
            time.sleep(2 + i * 2)
    return None


def minutes(iso):
    m = re.match(r"PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?", iso or "")
    return (int(m.group(1) or 0) * 60 + int(m.group(2) or 0)) if m else 0


def clean_title(t):
    t = re.sub(r"(?i)\b(full hd|tek parça|full izle|full film|hd izle|1080p|4k|türkçe dublaj full|izle)\b", " ", t)
    t = re.sub(r"[|•]+.*$", "", t)
    return re.sub(r"\s{2,}", " ", t).strip(" -–:|")


def main():
    found = {}  # video id -> tür
    quota_ok = True
    for i, (q, genre) in enumerate(QUERIES, 1):
        token = None
        for _ in range(PAGES):
            r = call("search", part="id", q=q, type="video", videoDuration="long", regionCode="TR",
                     relevanceLanguage="tr", maxResults=50, videoEmbeddable="true", safeSearch="moderate",
                     **({"pageToken": token} if token else {}))
            if r is None:
                quota_ok = False; break
            for it in r.get("items", []):
                found.setdefault(it["id"]["videoId"], genre)
            token = r.get("nextPageToken")
            if not token:
                break
        print(f"[{i}/{len(QUERIES)}] {q}: toplam {len(found)} aday", flush=True)
        if not quota_ok:
            break

    ids = list(found)
    films = []
    for j in range(0, len(ids), 50):
        r = call("videos", part="snippet,contentDetails,statistics,status", id=",".join(ids[j:j + 50]))
        if r is None:
            break
        for v in r.get("items", []):
            cd, st, sn, stat = v.get("contentDetails", {}), v.get("status", {}), v.get("snippet", {}), v.get("statistics", {})
            dur = minutes(cd.get("duration"))
            # Resmi/lisanslı, gömülebilir, 60 dk+ uzun filmler
            if not cd.get("licensedContent") or not st.get("embeddable") or dur < 60:
                continue
            if st.get("privacyStatus") != "public" or cd.get("contentRating", {}).get("ytRating") == "ytAgeRestricted":
                continue
            th = sn.get("thumbnails", {})
            thumb = (th.get("maxres") or th.get("standard") or th.get("high") or {}).get("url")
            films.append({
                "id": v["id"], "t": clean_title(sn.get("title", "")), "c": sn.get("channelTitle"),
                "g": found[v["id"]], "m": dur, "v": int(stat.get("viewCount", 0)),
                "y": (sn.get("publishedAt") or "")[:4], "img": thumb,
                "d": (sn.get("description") or "").strip()[:240],
                # Not defaultLanguage: that only denotes title/description translation.
                "al": sn.get("defaultAudioLanguage"),
                "audioTitle": sn.get("title", ""),

            })
    films.sort(key=lambda f: -f["v"])
    out = {"v": 1, "built": int(time.time()), "items": films}
    path = os.path.join(os.path.expanduser("~"), "youtube.json")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False)
    dl = os.path.expanduser("~/storage/downloads")
    if os.path.isdir(dl):
        with open(os.path.join(dl, "youtube.json"), "w", encoding="utf-8") as f:
            json.dump(out, f, ensure_ascii=False)
        print(f"\n✅ {len(films)} film bulundu. Dosya: İndirilenler/youtube.json")
    else:
        print(f"\n✅ {len(films)} film bulundu. Dosya: {path}")
        print("   İndirilenler'e kopyalamak için önce:  termux-setup-storage   sonra:  cp ~/youtube.json ~/storage/downloads/")


if __name__ == "__main__":
    main()
