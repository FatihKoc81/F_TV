#!/usr/bin/env python3
"""Açılış ölçümü için uygulamanın kendi sakladığı biçimde (XtreamSource.buildM3u) büyük IPTV listesi üretir.
Kullanım: olcum-liste.py paketler/stream.json.gz çıktı.m3u [film] [dizi] [kanal]"""
import gzip, json, random, sys
src, out = sys.argv[1], sys.argv[2]
nf, ns, nl = [int(x) for x in (sys.argv[3:6] + ["40000", "8000", "3000"][len(sys.argv[3:6]):])]
random.seed(7)
d = json.load(gzip.open(src))
films = [i for i in d["items"] if i.get("k") == "movie" and i.get("p")] + [m for m in d.get("meta", []) if m.get("p")]
shows = [i for i in d["items"] if i.get("k") == "show" and i.get("p")]
random.shuffle(films); random.shuffle(shows)
host = "http://10.0.2.2:8099"
fg = ["Aksiyon Filmleri", "Komedi Filmleri", "Dram", "Korku", "Bilim Kurgu", "Yerli Film", "Aile", "Gerilim", "Animasyon", "Belgesel"]
sg = ["Netflix Dizileri", "Yerli Diziler", "Amazon Prime", "HBO Max", "Disney+", "Yabancı Diziler", "Çizgi Film", "TV+ Dizileri"]
q = lambda s: str(s).replace('"', "'").replace(",", "‚").replace("\n", " ").strip()
o = ["#EXTM3U"]
for k in range(nl):
    o += [f'#EXTINF:-1 kind="live" tvg-id="k{k}.tr" tvg-logo="{host}/logo/{k}.png" group-title="Canlı • TR ⇒ Ulusal {k % 40}",TR: Kanal {k} HD', f"{host}/live/u/p/{k}.ts"]
for k in range(nf):
    f = films[k % len(films)]; t = f.get("t") or f.get("o") or f"Film {k}"; y = f.get("y") or 2015
    if k >= len(films) or k % 5 == 0: t = f"{t} {k}"
    r = round(random.uniform(4, 9), 1)
    o += [f'#EXTINF:-1 kind="movie" tvg-logo="{f["p"]}" group-title="Film • TR ⇒ {fg[k % len(fg)]}" rating="{round(r/2,1)}" year="{y}",{q(t)} | {y} | {r} | NF', f"{host}/movie/u/p/{100000+k}.mkv"]
for k in range(ns):
    f = shows[k % len(shows)]; t = f.get("t") or f.get("o") or f"Dizi {k}"
    if k >= len(shows): t = f"{t} {k}"
    o += [f'#EXTINF:-1 kind="series" tvg-logo="{f["p"]}" group-title="Dizi • TR ⇒ {sg[k % len(sg)]}" rating="4.1" year="{f.get("y") or 2018}" desc="{q(f.get("d") or "")[:240]}",{q(t)}', f"xtream-series://aHR0cDovLzEwLjAuMi4yOjgwOTkKdQpw/{k}"]
open(out, "w", encoding="utf-8").write("\n".join(o) + "\n")
print(f"{out}: {nf} film, {ns} dizi, {nl} kanal")
