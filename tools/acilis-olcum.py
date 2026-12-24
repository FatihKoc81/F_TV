#!/usr/bin/env python3
"""Açılış süresini ölçer (sahip 2026-12-24: "güncelledim, açılış 20 saniye sürdü").
Yayındaki APK'lar da ölçülebilsin diye süre ekran görüntüsünden bulunur: ana sayfa = ekranın %6'sından çoğu dolu.
Root'lu TV öykünücüsü ister. Kullanım: acilis-olcum.py liste.m3u eski.apk [yeni.apk ...]"""
import base64, io, os, re, subprocess, sys, time
from PIL import Image
PKG = os.environ.get("PKG", "com.iptvplayer.app"); OUT = "olcum"; os.makedirs(OUT, exist_ok=True)
rows = []
def adb(*a, **k): return subprocess.run(["adb", *a], capture_output=True, **k)
def sh(c): return adb("shell", c).stdout.decode(errors="replace").strip()
def frame():
    p = adb("exec-out", "screencap -p").stdout
    try: return Image.open(io.BytesIO(p)).convert("RGB").resize((480, 270))
    except Exception: return None
def dolu(im):
    g = im.convert("L"); return sum(1 for v in g.getdata() if v > 48) / (480 * 270)
def inject(m3u):
    sh(f"am force-stop {PKG}")
    adb("push", m3u, "/data/local/tmp/l.m3u")
    uid = sh(f"stat -c %u /data/data/{PKG}")
    src = "xtream:" + base64.urlsafe_b64encode(b"http://10.0.2.2:8099\nu\np").decode()
    n = open(m3u, encoding="utf-8").read().count("#EXTINF")
    js = f'[{{"id":"olcum","name":"IPTV hesabım","source":"{src}","updatedAt":1798000000000,"count":{n}}}]'.replace('"', "&quot;")
    open("iptv.xml", "w").write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"playlists\">{js}</string>\n</map>\n")
    adb("push", "iptv.xml", "/data/local/tmp/iptv.xml")
    d = f"/data/data/{PKG}"
    print(sh(f"mkdir -p {d}/files/playlists {d}/shared_prefs; cp /data/local/tmp/l.m3u {d}/files/playlists/olcum.m3u; cp /data/local/tmp/iptv.xml {d}/shared_prefs/iptv.xml; "
             f"chown -R {uid}:{uid} {d}/files {d}/shared_prefs; restorecon -R {d}; ls -la {d}/files {d}/files/playlists"))
def launch(ad, limit=150, settle=75):
    sh(f"am force-stop {PKG}"); time.sleep(3); adb("logcat", "-c")
    d = f"/data/data/{PKG}/files"; snap = sh(f"ls -s {d} | grep home") or "yok"
    t0 = time.monotonic(); subprocess.Popen(["adb", "shell", f"am start -n {PKG}/com.iptvplayer.app.MainActivity"], stdout=subprocess.DEVNULL)
    ilk = home = None; strip = []
    while time.monotonic() - t0 < limit:
        t = time.monotonic() - t0; im = frame()
        if im is None: continue
        v = dolu(im); strip.append((t, v, im))
        # Açılıştan önce ekranda launcher (dolu) durur: ana sayfa ancak uygulamanın koyu ilk ekranından sonra sayılır
        if ilk is None and v < 0.06: ilk = t
        if ilk is not None and v > 0.06:
            home = t; break
    time.sleep(settle)
    son = frame()
    if son: strip.append((time.monotonic() - t0, dolu(son), son))
    logs = sh("logcat -d -v time | grep -E 'FTV-acilis|FTV-donma.*donma|Displayed com.iptv|ANR in|FATAL|OutOfMemory|Davey|Skipped' | head -60")
    keep = strip[:: max(1, len(strip) // 10)][-10:] + strip[-2:]
    w = Image.new("RGB", (480 * 4, 290 * ((len(keep) + 3) // 4)))
    from PIL import ImageDraw
    for i, (t, v, im) in enumerate(keep):
        w.paste(im, (480 * (i % 4), 290 * (i // 4) + 20)); ImageDraw.Draw(w).text((480 * (i % 4) + 4, 290 * (i // 4) + 4), f"{t:.1f} sn dolu {v:.3f}", fill="white")
    w.save(f"{OUT}/{len(rows):02d}-{re.sub('[^a-z0-9]+', '-', ad.lower())}.jpg", quality=80)
    r = f"OLCUM | {ad} | ana sayfa {home and round(home, 1)} sn | ilk gorunen {ilk and round(ilk, 1)} sn | kayitli sayfa once: {snap}"
    print(r); print(logs); rows.append(r); sys.stdout.flush()
m3u, *apks = sys.argv[1:]
print(adb("root").stdout.decode()); time.sleep(4); adb("wait-for-device"); time.sleep(2)
if "uid=0" not in sh("id"): sys.exit("root yok: liste yerleştirilemez")
print(sh("id; getprop ro.build.version.release; nproc"))
adb("shell", "wm size 1920x1080; wm density 320; settings put global window_animation_scale 0; settings put global package_verifier_enable 0")
for i, apk in enumerate(apks):
    v = os.path.basename(apk).replace(".apk", "")
    if i == 0:
        print(adb("install", "-r", apk).stdout.decode()); sh(f"am start -n {PKG}/com.iptvplayer.app.MainActivity"); time.sleep(40); inject(m3u)
        sh(f"rm -f /data/data/{PKG}/files/home*.bin")
        launch(f"{v} kayitsiz ilk acilis"); launch(f"{v} normal acilis"); launch(f"{v} normal acilis 2")
    else:
        # TV'deki gibi: eski sürüm açıkken (ilk 25 sn içinde) güncelleme kurulur, sistem uygulamayı kapatır
        sh(f"am start -n {PKG}/com.iptvplayer.app.MainActivity"); time.sleep(14)
        print(adb("install", "-r", apk).stdout.decode())
        launch(f"{v} guncellemeden hemen sonra"); launch(f"{v} normal acilis")
        sh(f"am force-stop {PKG}; rm -f /data/data/{PKG}/files/home*.bin"); launch(f"{v} kayitsiz acilis")
print("\n".join(rows)); open(f"{OUT}/sonuc.txt", "w").write("\n".join(rows) + "\n")
