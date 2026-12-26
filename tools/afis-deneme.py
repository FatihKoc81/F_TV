#!/usr/bin/env python3
"""Afiş denemesi (sahip 2026-12-26: "Bu neden oluyor. İçleri boş."): katalog afişlerinin sunucusu cevap vermezken ana sayfadaki kartlar.
Yayındaki APK'lar değiştirilmeden denenir: öykünücünün DNS'i images.justwatch.com'u bu makineye çevirir, 443'teki kapı isteği
tutup hiç cevap vermez (asili), hemen kapatır (kapali) ya da gerçek sunucuya geçirir (acik). IPTV filmlerinin afişleri 8099'dan gelir.
Kullanım: sunucu:  afis-deneme.py sunucu www
          liste:   afis-deneme.py liste paketler/stream.json.gz www/liste.m3u
          deneme:  PKG=... afis-deneme.py dene AD uygulama.apk liste.m3u"""
import base64, colorsys, functools, gzip, http.server, io, json, os, random, re, socket, subprocess, sys, threading, time
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw, ImageFont, ImageStat

HOST = "images.justwatch.com"; MODE = "/tmp/afis-kapisi"; W = "http://10.0.2.2:8099"

# ---------------------------------------------------------------- sunucu
def font(n):
    for p in ("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf"):
        if os.path.exists(p): return ImageFont.truetype(p, n)
    return ImageFont.load_default(n)

@functools.lru_cache(4096)
def poster(k, title):
    r = random.Random(k); h = r.random()
    c = lambda s, v, d=0.0: tuple(int(x * 255) for x in colorsys.hsv_to_rgb((h + d) % 1, s, v))
    im = Image.new("RGB", (400, 600)); d = ImageDraw.Draw(im)
    a, b = c(.75, .25), c(.6, .85, .08)
    for y in range(600): d.line([(0, y), (400, y)], fill=tuple(int(a[i] + (b[i] - a[i]) * y / 600) for i in range(3)))
    d.ellipse([60 + r.randint(0, 120), 90, 240 + r.randint(0, 120), 330], fill=c(.35, .95, .5)); d.rectangle([0, 430, 400, 600], fill=c(.8, .15))
    f = font(40); y = 445
    for w in title.upper().split()[:3]: d.text((20, y), w[:15], font=f, fill="white"); y += 48
    o = io.BytesIO(); im.save(o, "JPEG", quality=85); return o.getvalue()

def serve(root):
    names = {}
    try: names = json.load(open(os.path.join(root, "adlar.json")))
    except OSError: pass
    class H(http.server.SimpleHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        def __init__(s, *a, **k): super().__init__(*a, directory=root, **k)
        def log_message(s, *a): pass
        def do_GET(s):
            m = re.match(r"/afis/(\d+)\.jpg", s.path)
            if not m: return super().do_GET()
            b = poster(int(m[1]), names.get(m[1], "Film " + m[1]))
            s.send_response(200); s.send_header("Content-Type", "image/jpeg"); s.send_header("Content-Length", str(len(b))); s.end_headers(); s.wfile.write(b)
    threading.Thread(target=http.server.ThreadingHTTPServer(("0.0.0.0", 8099), H).serve_forever, daemon=True).start()
    real = [a for a in os.environ.get("GERCEK_IP", "").split() if a]
    count = {"asili": 0, "kapali": 0, "acik": 0}
    def pipe(a, b):
        try:
            while (x := a.recv(65536)): b.sendall(x)
        except OSError: pass
        for q in (a, b):
            try: q.shutdown(socket.SHUT_RDWR)
            except OSError: pass
    def gate(c):
        mode = (open(MODE).read().strip() if os.path.exists(MODE) else "asili") or "asili"
        count[mode] = count.get(mode, 0) + 1
        open(MODE + ".sayi", "w").write(json.dumps(count))
        try:
            if mode == "kapali": return
            if mode == "asili":
                c.settimeout(120)
                while c.recv(65536): pass   # alır, hiç cevap vermez
                return
            up = socket.create_connection((real[0], 443), 10)
            threading.Thread(target=pipe, args=(up, c), daemon=True).start(); pipe(c, up)
        except OSError: pass
        finally: c.close()
    s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); s.bind(("0.0.0.0", 443)); s.listen(256)
    print("hazır", real, flush=True)
    while True: threading.Thread(target=gate, args=(s.accept()[0],), daemon=True).start()

# ---------------------------------------------------------------- liste (sahibininkine benzer: katalogla eşleşen filmler + "Yerli Filmler")
def make_list(src, out):
    d = json.load(gzip.open(src)); seen = set(); films = []
    for f in sorted(d["meta"], key=lambda x: -(x.get("n") or 0)):
        k = (f.get("t"), f.get("y"))
        if f.get("p") and f.get("t") and (f.get("y") or 0) >= 1995 and k not in seen and "|" not in f["t"]: seen.add(k); films.append(f)
    films = films[:1500]; lines = ["#EXTM3U"]; names = {}
    for i, f in enumerate(films):
        names[str(i)] = f["t"]; g = (f.get("g") or ["Dram"])[0]
        lines += [f'#EXTINF:-1 tvg-logo="{W}/afis/{i}.jpg" group-title="TR {g} Filmleri",{f["t"]} ({f["y"]})', f"{W}/movie/u/p/{100000 + i}.mp4"]
    a = ["Mavi", "Uzak", "Sessiz", "Eski", "Küçük", "Büyük", "Son", "İlk", "Kayıp", "Güzel"]; b = ["Köy", "Deniz", "Sokak", "Mahalle", "Yaz", "Kış", "Düğün", "Yolcu", "Bahçe", "Mektup"]
    for j in range(600):
        i = 5000 + j; t = f"{a[j % 10]} {b[(j // 10) % 10]}" + (f" {j // 100 + 1}" if j >= 100 else ""); names[str(i)] = t
        lines += [f'#EXTINF:-1 tvg-logo="{W}/afis/{i}.jpg" group-title="TR ⇒ Yerli Filmler",{t} (2019)', f"{W}/movie/u/p/{100000 + i}.mp4"]
    open(out, "w", encoding="utf-8").write("\n".join(lines) + "\n")
    json.dump(names, open(os.path.join(os.path.dirname(out) or ".", "adlar.json"), "w")); print(len(films), "eşleşen,", 600, "yerli")

# ---------------------------------------------------------------- deneme
PKG = os.environ.get("PKG", "com.iptvplayer.app"); OUT = "afis-kanit"
def adb(*a): return subprocess.run(["adb", *a], capture_output=True)
def sh(c): return adb("shell", c).stdout.decode(errors="replace").strip()
def mode(m): open(MODE, "w").write(m)
def screen():
    p = adb("exec-out", "screencap -p").stdout
    return Image.open(io.BytesIO(p)).convert("RGB")
def dump():
    for _ in range(4):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml"); x = adb("exec-out", "cat /sdcard/ui.xml").stdout
        try: return ET.fromstring(x)
        except ET.ParseError: time.sleep(1)
    return ET.Element("bos")
def box(n): return [int(v) for v in re.findall(r"-?\d+", n.get("bounds", "0 0 0 0"))]
def cards(root):
    """Dik kartlar: TV'de her kartın açıklaması filmin adıdır; afişin yerinde ad yazıyorsa kartın içinde ayrıca yazı bulunur."""
    out = []
    for n in root.iter("node"):
        x0, y0, x1, y1 = box(n); w, h = x1 - x0, y1 - y0
        if n.get("content-desc") and 120 <= w <= 330 and 180 <= h <= 420 and y0 >= 90 and y1 <= 1080:
            out.append((any((d.get("text") or "").strip() for d in n.iter("node")), (x0, y0, x1, y1)))
    return out
def kind(im, b):
    x0, y0, x1, y1 = b; w, h = x1 - x0, y1 - y0
    c = im.crop((x0 + w // 9, y0 + h // 9, x1 - w // 9, y1 - h // 9)); st = ImageStat.Stat(c.convert("L"))
    return "bos" if st.stddev[0] < 3.5 else "afis"
def look(tag, note=""):
    root = dump(); im = screen(); k = [(t, "yazi" if t else kind(im, b)) for t, b in cards(root)]
    n = {x: sum(1 for _, y in k if y == x) for x in ("afis", "yazi", "bos")}
    texts = [n_.get("text") for n_ in root.iter("node") if n_.get("text")]
    im.save(f"{OUT}/{tag}.png"); print(f"KART | {tag} | afiş {n['afis']} yazı {n['yazi']} BOŞ {n['bos']} | {note} | sıralar: {[t for t in texts if t not in ('Ara','Filmler','Diziler','Canlı TV','Kategoriler') and 'Gör' not in t][:6]}", flush=True)
    return n, texts
def key(k, wait=1.6): sh(f"input keyevent KEYCODE_DPAD_{k}"); time.sleep(wait)
def alive(): return bool(sh(f"pidof {PKG}")) and not sh(f"logcat -d | grep -E 'ANR in {PKG}|Process: {PKG}, PID' | head -1")
def install(apk, m3u):
    sh(f"pm uninstall {PKG}"); print(adb("install", "-r", apk).stdout.decode().strip())
    adb("push", m3u, "/data/local/tmp/l.m3u"); n = open(m3u, encoding="utf-8").read().count("#EXTINF")
    js = f'[{{"id":"afis","name":"Deneme","source":"{W}/liste.m3u","updatedAt":{int(time.time() * 1000)},"count":{n}}}]'.replace('"', "&quot;")
    open("/tmp/iptv.xml", "w").write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"playlists\">{js}</string>\n</map>\n")
    adb("push", "/tmp/iptv.xml", "/data/local/tmp/iptv.xml"); d = f"/data/data/{PKG}"; uid = sh(f"stat -c %u {d}")
    # Film paketi cihaza hazır konur: GitHub koşu makinesinin indirmesini reddedince deneme bozulmasın
    adb("push", "paketler/stream.json.gz", "/data/local/tmp/stream.json.gz")
    sh(f"mkdir -p {d}/files/playlists {d}/shared_prefs; cp /data/local/tmp/stream.json.gz {d}/files/stream.json.gz; touch {d}/files/stream.json.gz; cp /data/local/tmp/l.m3u {d}/files/playlists/afis.m3u; cp /data/local/tmp/iptv.xml {d}/shared_prefs/iptv.xml; chown -R {uid}:{uid} {d}/files {d}/shared_prefs; restorecon -R {d}")
def launch():
    sh(f"am force-stop {PKG}"); time.sleep(2); adb("logcat", "-c"); sh(f"am start -n {PKG}/com.iptvplayer.app.MainActivity")
    for _ in range(40):
        time.sleep(4)
        if any(n.get("text") == "Oynat" for n in dump().iter("node")): return True
    return False
def to_row(name, limit=30):
    for i in range(limit):
        if any((n.get("text") or "").endswith(name) and box(n)[1] < 800 for n in dump().iter("node")): return i
        key("DOWN")
    return -1
def test(ad, apk, m3u):
    os.makedirs(OUT, exist_ok=True); bad = []
    adb("root"); time.sleep(4); adb("wait-for-device")
    if "uid=0" not in sh("id"): sys.exit("root yok")
    sh("settings put system accelerometer_rotation 0; settings put system user_rotation 0; wm size 1920x1080; wm density 320; settings put global package_verifier_enable 0")
    time.sleep(3); size = screen().size; print("ekran", size)
    if size[0] < size[1]:  # dik duran öykünücü: yatay çevrilir
        sh("settings put system user_rotation 1"); time.sleep(3); size = screen().size; print("çevrildi", size)
    if size != (1920, 1080): sys.exit(f"TV ekranı kurulamadı: {size}")
    strict = os.environ.get("KATI") == "1"
    for m in os.environ.get("KAPILAR", "asili kapali").split():
        mode(m); install(apk, m3u); print(f"=== {ad} | kapı {m} ===", flush=True)
        if not launch(): bad.append(f"{m}: ana sayfa açılmadı"); look(f"{ad}-{m}-acilmadi"); print(sh("logcat -d -v time | grep -E 'FTV|AndroidRuntime|System.err|OutOfMemory' | tail -40")); continue
        look(f"{ad}-{m}-0-ana"); key("DOWN"); key("DOWN"); time.sleep(3); look(f"{ad}-{m}-1-ilk-siralar", "3 sn")
        time.sleep(20); n, _ = look(f"{ad}-{m}-2-ilk-siralar", "25 sn")
        if n["bos"] or n["yazi"]: bad.append(f"{m}: ilk sıralar {n}")
        r = to_row("Yerli Filmler"); time.sleep(12); n, _ = look(f"{ad}-{m}-3-yerli", f"{r} basış, 12 sn sonra")
        if n["bos"] or n["yazi"] or not n["afis"]: bad.append(f"{m}: Yerli Filmler çevresi {n}")
        time.sleep(30); n, _ = look(f"{ad}-{m}-4-yerli", "45 sn sonra")
        if n["bos"] or not n["afis"]: bad.append(f"{m}: bekleyince {n}")
        if not alive(): bad.append(f"{m}: çöktü ya da dondu")
        if m == "asili" and strict:
            # İkinci açılış: sunucunun kapalı olduğu bilinir, beklenmez
            launch(); key("DOWN"); key("DOWN"); time.sleep(2); n, _ = look(f"{ad}-{m}-5-ikinci-acilis", "2 sn")
            if n["bos"] or n["yazi"]: bad.append(f"ikinci açılış {n}")
            mode("acik"); time.sleep(100); n, _ = look(f"{ad}-{m}-6-sunucu-dondu", "sunucu 100 sn önce açıldı")
            if n["bos"] or n["yazi"] or not alive(): bad.append(f"sunucu dönünce {n}")
            for _ in range(4): key("DOWN")
            time.sleep(8); n, _ = look(f"{ad}-{m}-7-sunucu-dondu", "4 basış sonra")
            if n["bos"] or n["yazi"]: bad.append(f"sunucu dönünce aşağıda {n}")
        print("istek sayısı", open(MODE + ".sayi").read() if os.path.exists(MODE + ".sayi") else "-"); print(sh(f"logcat -d -v time | grep -E 'FTV-afis|FTV-donma|ANR in|FATAL|OutOfMemory' | head -30"))
    print(f"SONUC | {ad} | " + ("GEÇTİ" if not bad else "KALDI: " + " ; ".join(bad)))
    if strict and bad: sys.exit(1)

if sys.argv[1] == "sunucu": serve(sys.argv[2])
elif sys.argv[1] == "liste": make_list(sys.argv[2], sys.argv[3])
else: test(*sys.argv[2:5])
