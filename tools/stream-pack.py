#!/usr/bin/env python3
"""Abonelikli 20 platformun (Netflix, HBO Max, Prime Video, Disney+…) Türkiye kataloğu (stream.json.gz). Kaynak: JustWatch (anahtar gerekmez).
Uygulama yalnız sahibin üyeliği açık olan platformun filmlerini/dizilerini gösterir; dokununca o platformun
kendi uygulamasında açılır (dosya barındırılmaz). Kullanım: python3 tools/stream-pack.py paketler/stream.json.gz
"""
import gzip, json, sys, time, urllib.request

OUT = sys.argv[1] if len(sys.argv) > 1 else "stream.json.gz"
API = "https://apis.justwatch.com/graphql"
IMG = "https://images.justwatch.com"
PER_KIND = {"MOVIE": 1000, "SHOW": 600}  # platform başına en çok izlenen film / dizi
TOP_RATED = 400  # platform başına ayrıca en yüksek IMDb puanlı filmler
# JustWatch tür kodu -> uygulamadaki (TMDB) Türkçe tür adı
GENRES = {"act": "Aksiyon", "ani": "Animasyon", "cmy": "Komedi", "crm": "Suç", "doc": "Belgesel", "drm": "Dram",
          "fml": "Aile", "fnt": "Fantastik", "hst": "Tarih", "hrr": "Korku", "msc": "Müzik", "trl": "Gerilim",
          "rma": "Romantik", "scf": "Bilim-Kurgu", "spt": "Spor", "war": "Savaş", "wsn": "Vahşi Batı",
          "rly": "Gerçeklik", "eur": "Avrupa"}
# platform anahtarı -> JustWatch adında aranan metin
# platform anahtarı -> JustWatch adında aranan metinler (uygulamadaki StreamSource.Platform ile aynı anahtarlar).
# Türkiye'de olmayanlar atlanır.
WANT = {
    "netflix": ["netflix"], "hbomax": ["hbo max", "max"], "prime": ["amazon prime video", "prime video"],
    "disney": ["disney plus", "disney+"], "appletv": ["apple tv plus", "apple tv+"], "mubi": ["mubi"],
    "exxen": ["exxen"], "gain": ["gain"], "tod": ["tod"], "tabii": ["tabii"], "tvplus": ["tv+", "tv plus"],
    "tivibu": ["tivibu"], "dsmart": ["d-smart go", "dsmart go", "d-smart"], "crunchyroll": ["crunchyroll"],
    "youtube": ["youtube premium"], "paramount": ["paramount plus", "paramount+"], "viki": ["rakuten viki", "viki"],
    "shahid": ["shahid vip", "shahid"], "filmbox": ["filmbox+", "filmbox"], "bein": ["bein connect"],
    # Yasal ücretsiz (reklamlı) film siteleri (sahip 2026-12-12); film o sitenin kendi sayfasında açılır
    "pluto": ["pluto tv"], "plex": ["plex", "plex channel"], "tubi": ["tubi tv", "tubi"], "filmzie": ["filmzie"],
    "foundtv": ["found tv"], "jwtv": ["justwatch tv", "justwatch tv beta"], "bloodstream": ["bloodstream"],
    "artiflix": ["artiflix"], "movieme": ["movieme"], "takflix": ["takflix"], "cultpix": ["cultpix"],
    "puhutv": ["puhutv"], "popcornflix": ["popcornflix"],
}
FREE = {"pluto", "plex", "tubi", "filmzie", "foundtv", "jwtv", "bloodstream", "artiflix", "movieme", "takflix",
        "cultpix", "puhutv", "popcornflix"}

Q_PACKAGES = "query($c:Country!){packages(country:$c,platform:WEB){packageId clearName shortName technicalName}}"
Q_TITLES = """query($c:Country!,$l:Language!,$f:TitleFilter,$after:String){
 popularTitles(country:$c,first:40,after:$after,filter:$f,sortBy:SORT){
  pageInfo{endCursor hasNextPage}
  edges{node{id objectId objectType
   content(country:$c,language:$l){title originalTitle originalReleaseYear runtime shortDescription ageCertification
    posterUrl backdrops{backdropUrl} genres{shortName} scoring{imdbScore imdbVotes}
    credits{role name}}
   offers(country:$c,platform:WEB){monetizationType standardWebURL audioLanguages package{shortName}}EXTRA}}}}"""
# Dizilerin sezon ve bölüm sayısı; JustWatch bu alanları kabul etmezse sorgu bunlarsız sürer
SHOW_EXTRA = " ... on Show{totalSeasonCount seasons{totalEpisodeCount}}"
extra_ok = [True]


def gql(query, **variables):
    body = json.dumps({"query": query, "variables": variables}).encode()
    for i in range(10):
        try:
            req = urllib.request.Request(API, body, {"Content-Type": "application/json", "User-Agent": "Mozilla/5.0"})
            with urllib.request.urlopen(req, timeout=60) as r:
                d = json.loads(r.read())
            if d.get("errors"):
                raise RuntimeError(json.dumps(d["errors"])[:500])
            time.sleep(0.4)  # JustWatch hız sınırına takılmamak için
            return d["data"]
        except (urllib.error.URLError, TimeoutError) as e:
            if isinstance(e, urllib.error.HTTPError) and not (e.code == 429 or e.code >= 500):
                if e.code == 422:
                    raise RuntimeError("422: " + e.read().decode(errors="replace")[:500])
                raise
            time.sleep(5 + i * 6); continue
        except urllib.error.HTTPError as e:
            if e.code == 422:
                raise RuntimeError("422: " + e.read().decode(errors="replace")[:500])
            if e.code in (429,) or e.code >= 500:
                time.sleep(5 + i * 6); continue
            raise
    raise RuntimeError("JustWatch yanıt vermedi")


def img(path, profile):
    if not path:
        return None
    return IMG + path.replace("{profile}", profile).replace("{format}", "jpg")


def provider_audio_languages(offers, provider, url):
    """Audio evidence for the exact provider and chosen web offer; no inference from locale/title."""
    return sorted({str(language).lower() for offer in offers or []
                   if (offer.get("package") or {}).get("shortName") == provider
                   and offer.get("standardWebURL") == url and url
                   for language in offer.get("audioLanguages") or []
                   if isinstance(language, str) and language})


def main():
    pk = gql(Q_PACKAGES, c="TR")["packages"]
    chosen = {}
    for key, names in WANT.items():
        for name in names:  # önce tam ad ("HBO Max"), yoksa kısa ad ("Max")
            hit = [p for p in pk if p["clearName"].lower() == name] or \
                  [p for p in pk if p["clearName"].lower().startswith(name) and "amazon" not in p["clearName"].lower()
                   and "ads" not in p["clearName"].lower() and "channel" not in p["clearName"].lower()]
            if hit:
                chosen[key] = hit[0]; break
    print("platformlar:", {k: (v["clearName"], v["shortName"]) for k, v in chosen.items()})
    if not chosen:
        raise SystemExit("Platform bulunamadı")
    items, seen = [], set()
    for key, p in chosen.items():
        for kind, sort, limit in (("MOVIE", "POPULAR", PER_KIND["MOVIE"]), ("MOVIE", "IMDB_SCORE", TOP_RATED),
                                  ("SHOW", "POPULAR", PER_KIND["SHOW"] if key not in FREE else 300)):
            after, n = None, 0
            while n < limit:
                try:
                    f = {"packages": [p["shortName"]], "objectTypes": [kind]}
                    q = Q_TITLES.replace("SORT", sort)
                    try:
                        d = gql(q.replace("EXTRA", SHOW_EXTRA if kind == "SHOW" and extra_ok[0] else ""),
                                c="TR", l="tr", after=after, f=f)["popularTitles"]
                    except Exception as e2:
                        if not (kind == "SHOW" and extra_ok[0]):
                            raise
                        print("bölüm sayısı alınamadı:", str(e2)[:200]); extra_ok[0] = False
                        d = gql(q.replace("EXTRA", ""), c="TR", l="tr", after=after, f=f)["popularTitles"]
                except Exception as e:  # bir platform/sıra alınamazsa o kadarı atlanır, paket yine yazılır
                    print("atlandı:", p["clearName"], kind, sort, str(e)[:200]); break
                for e in d["edges"]:
                    node, c = e["node"], e["node"]["content"]
                    url = next((o["standardWebURL"] for o in node.get("offers") or []
                                if o["package"]["shortName"] == p["shortName"] and o.get("standardWebURL")), None)
                    if (key, node["id"]) in seen:
                        continue
                    sc = c.get("scoring") or {}
                    # puan listesinde az oylu filmler alınmaz
                    if sort == "IMDB_SCORE" and (sc.get("imdbVotes") or 0) < 5000:
                        continue
                    seen.add((key, node["id"])); n += 1
                    cr = c.get("credits") or []
                    items.append({k: v for k, v in {
                        "id": node["id"], "pf": key, "k": "show" if kind == "SHOW" else "movie",
                        "t": c.get("title"), "o": c.get("originalTitle") if c.get("originalTitle") != c.get("title") else None,
                        "y": c.get("originalReleaseYear"), "d": c.get("shortDescription"), "r": c.get("runtime"),
                        "a": c.get("ageCertification"),
                        "p": img(c.get("posterUrl"), "s332"),
                        "b": img(((c.get("backdrops") or [{}])[0] or {}).get("backdropUrl"), "s1440"),
                        "g": [GENRES[g["shortName"]] for g in c.get("genres") or [] if g["shortName"] in GENRES],
                        "v": sc.get("imdbScore"), "n": sc.get("imdbVotes"),
                        "c": [x["name"] for x in cr if x.get("role") == "ACTOR"][:3],
                        "dr": [x["name"] for x in cr if x.get("role") == "DIRECTOR"][:2],
                        "u": url,
                        "audio_languages": provider_audio_languages(node.get("offers"), p["shortName"], url),
                        "s": node.get("totalSeasonCount"),
                        "e": sum((x or {}).get("totalEpisodeCount") or 0 for x in node.get("seasons") or []) or None,
                    }.items() if k == "audio_languages" or v not in (None, [], "")})
                if not d["pageInfo"]["hasNextPage"]:
                    break
                after = d["pageInfo"]["endCursor"]
            print(f"{p['clearName']:<20} {kind:<6} {sort:<10} {n}")
    if len(items) < 500:
        raise SystemExit("çok az kayıt; eski paket korunuyor")
    meta = collect_meta()
    pack = {"made": int(time.time()), "source": "JustWatch", "region": "TR",
            "platforms": {k: v["clearName"] for k, v in chosen.items()}, "items": items, "meta": meta}
    with gzip.open(OUT, "wt", encoding="utf-8") as fh:
        json.dump(pack, fh, ensure_ascii=False, separators=(",", ":"))
    print(f"{len(items)} kayıt -> {OUT}")


def collect_meta():
    """Teyit listesi (sahip 2026-12-12): platformdan bağımsız, IMDb puanı ve oy sayısı belli filmler.
    Uygulama IPTV filmlerini bununla eşleştirir; sağlayıcının kendi puanı sıralamada kullanılmaz."""
    meta, seen = [], set()
    for sort, limit, f in (("POPULAR", 6000, {"objectTypes": ["MOVIE"]}),
                           ("IMDB_SCORE", 4000, {"objectTypes": ["MOVIE"], "imdbVotes": {"min": 25000}}),
                           ("IMDB_SCORE", 2000, {"objectTypes": ["MOVIE"]})):
        after, n, pages = None, 0, 0
        while n < limit and pages < 250:
            pages += 1
            try:
                d = gql(Q_TITLES.replace("SORT", sort).replace("EXTRA", ""), c="TR", l="tr", after=after, f=f)["popularTitles"]
            except Exception as e:
                print("teyit atlandı:", sort, f, str(e)[:200]); break
            for e in d["edges"]:
                node, c = e["node"], e["node"]["content"]
                sc = c.get("scoring") or {}
                if node["id"] in seen or not sc.get("imdbScore") or (sc.get("imdbVotes") or 0) < 3000:
                    continue
                seen.add(node["id"]); n += 1
                cr = c.get("credits") or []
                meta.append({k: v for k, v in {
                    "t": c.get("title"), "o": c.get("originalTitle") if c.get("originalTitle") != c.get("title") else None,
                    "y": c.get("originalReleaseYear"), "d": c.get("shortDescription"), "r": c.get("runtime"),
                    "p": img(c.get("posterUrl"), "s332"),
                    "b": img(((c.get("backdrops") or [{}])[0] or {}).get("backdropUrl"), "s1440"),
                    "g": [GENRES[g["shortName"]] for g in c.get("genres") or [] if g["shortName"] in GENRES],
                    "v": sc.get("imdbScore"), "n": sc.get("imdbVotes"),
                    "c": [x["name"] for x in cr if x.get("role") == "ACTOR"][:3],
                    "dr": [x["name"] for x in cr if x.get("role") == "DIRECTOR"][:2],
                }.items() if v not in (None, [], "")})
            if not d["pageInfo"]["hasNextPage"]:
                break
            after = d["pageInfo"]["endCursor"]
        print(f"teyit {sort:<10} {n}")
    return meta


if __name__ == "__main__":
    main()
