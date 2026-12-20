#!/usr/bin/env python3
"""Açılış testi için gerçeğe benzer büyük IPTV listesi (M3U) üretir (sahip 2026-12-20).

Sahibin TV'sindeki gibi binlerce film ve dizi bölümü: bir kısmı platform paketindeki filmlerle aynı adda
(puanlı, ana sayfa sıralarına girer), bir kısmının resmi YATAY (sağlayıcıların sık yaptığı gibi), canlı kanallar da var.
Kullanım: smoke-catalog.py paketler/stream.json.gz çıktı.m3u [film_sayısı]
"""
import gzip, json, random, sys

src, out = sys.argv[1], sys.argv[2]
n = int(sys.argv[3]) if len(sys.argv) > 3 else 12000
random.seed(7)
d = json.load(gzip.open(src))
films = [i for i in d["items"] if i.get("k") == "movie" and i.get("p")] + [m for m in d.get("meta", []) if m.get("p")]
random.shuffle(films)
host = "http://10.0.2.2:8099"
groups = ["Aksiyon", "Komedi", "Dram", "Korku", "Bilim Kurgu", "Yerli Film", "Aile", "Gerilim", "Animasyon", "Belgesel"]
lines = ["#EXTM3U"]
for k in range(120):  # canlı kanallar
    lines += [f'#EXTINF:-1 tvg-logo="https://picsum.photos/seed/c{k}/400/225" group-title="Ulusal",Kanal {k} HD',
              f"{host}/live/u/p/{k}.ts"]
for k in range(n):
    f = films[k % len(films)]
    t = f.get("t") or f.get("o") or f"Film {k}"
    y = f.get("y") or 2015
    wide = k % 3 == 0  # her üç filmden birinin resmi yatay
    unknown = k % 5 == 0  # paketle eşleşmeyen ad: sağlayıcının kendi resmi kalır
    name = f"{t} ({y})" if not unknown else f"{t} Özel Kesim {k} ({y})"
    logo = (f.get("b") or f["p"]) if wide else f["p"]
    if k >= len(films): name = f"{t} {k} ({y})"
    lines += [f'#EXTINF:-1 tvg-logo="{logo}" group-title="{groups[k % len(groups)]}",{name}', f"{host}/movie/u/p/{100000 + k}.mp4"]
for s in range(150):  # bölüm bölüm dizi (film gibi verilen)
    for e in range(1, 31):
        lines += [f'#EXTINF:-1 tvg-logo="https://picsum.photos/seed/s{s}/600/338" group-title="Yerli Dizi",Dizi {s} {e}. Bölüm',
                  f"{host}/movie/u/p/{500000 + s * 100 + e}.mp4"]
open(out, "w", encoding="utf-8").write("\n".join(lines) + "\n")
print(f"{out}: {n} film, 120 kanal, 4500 bölüm")
