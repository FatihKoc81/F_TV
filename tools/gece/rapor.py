"""Hata raporlarını okur, sadeleştirir ve gruplar. Rapor alıcısı herkese açıktır: içindeki serbest yazı hiçbir yere taşınmaz,
yalnız sürüm, hata sınıfı ve biçimi tutan yığın satırları kalır. Uygulama satırları depodaki gerçek bir dosyaya denk gelmelidir."""
import datetime as dt
import hashlib
import pathlib
import re
import subprocess

KARE = re.compile(r"^\s*at\s+(?:[\w.]+/)?([\w$.<>-]{3,200})\(([^()]{1,90})\)\s*$")
SINIF = re.compile(r"^(?:Exception in thread \"[^\"]{1,60}\" )?([A-Za-z_][\w$]*(?:\.[\w$]+){1,12})(?::|\s*$)")
SURUM = re.compile(r"^1\.0\.\d{1,5}$")
UYGULAMA = "com.iptvplayer.app."
BILINEN = ("android.", "androidx.", "java.", "javax.", "kotlin.", "kotlinx.", "com.android.", "com.google.android.", "dalvik.", "coil.", "libcore.", "sun.", "okhttp3.", "okio.")
TURLER = ("cokme", "donma", "acilis")


def git(depo, *a, tamam=(0,)):
    r = subprocess.run(["git", "-C", str(depo), *a], capture_output=True, text=True)
    if r.returncode not in tamam:
        raise RuntimeError(f"git {a[0]}: {r.stderr.strip()[-300:]}")
    return r


def kareler(satirlar):
    out = []
    for s in satirlar:
        m = KARE.match(s)
        if not m:
            continue
        ad, yer = m.groups()
        yer = {"Native Method": "Native", "Unknown Source": "Unknown"}.get(yer, yer.replace("Unknown Source:", "Unknown:"))
        if ad.startswith((UYGULAMA,) + BILINEN) and re.fullmatch(r"[\w$.-]{1,80}(?::\d{1,6})?", yer):
            out.append(f"{ad}({yer})")
    return out


def cozumle(metin):
    """(hata sınıfı, kareler): asıl neden (son "Caused by") önce gelir."""
    # Google'ın ANR kaydı bütün iş parçacıklarını taşır; yalnız ana iş parçacığı alınır
    ana = re.search(r'^"main".*?(?=^\s*$|^"|\Z)', metin, re.M | re.S)
    satirlar = (ana.group(0) if ana else metin).splitlines()
    bolumler, sinif = [[]], ""
    for s in satirlar:
        neden = s.strip().startswith("Caused by: ")
        m = SINIF.match(s.strip().removeprefix("Caused by: ")) if neden or (not sinif and not KARE.match(s)) else None
        if neden:
            bolumler.append([])
        if m and (neden or re.search(r"(Exception|Error|Throwable)$", m.group(1))):
            sinif = m.group(1)
        bolumler[-1].append(s)
    out = []
    for b in reversed(bolumler):
        out += [k for k in kareler(b) if k not in out]
    # Uygulamanın kendi satırları sığmadan kesilmesin: önce ilk 14, içinde uygulama satırı yoksa ilk uygulama satırına kadar kısaltılır
    ilk = next((i for i, k in enumerate(out) if k.startswith(UYGULAMA)), None)
    if ilk is not None and ilk > 8:
        out = out[:4] + out[ilk - 2:]
    return sinif[:150], out[:14]


def sanal(r):
    """Rapor GitHub'daki sanal TV denemesinden mi? 1.0.369'dan önceki sürümler bunu yazmıyordu; orada cihaz saati UTC'dir."""
    if r.get("device"):
        return r["device"].startswith("sanal")
    try:
        at = dt.datetime.strptime(r.get("at", ""), "%Y-%m-%d %H:%M:%S")
        got = dt.datetime.strptime(r["got"][:19], "%Y-%m-%dT%H:%M:%S")
    except (ValueError, KeyError):
        return False
    return abs((got - at).total_seconds()) < 900


def dosya(kare, kok):
    """Uygulama karesinin depodaki dosyası (kok: app/src/main/java ya da play/src/main/java) ya da None."""
    m = re.fullmatch(r"([\w$.<>-]+)\(([\w-]+\.kt)(?::\d+)?\)", kare)
    if not m or not kare.startswith(UYGULAMA):
        return None
    # Sınıf adı büyük harfle başlar; ondan önceki parçalar pakettir
    ad = m.group(1).split(".")
    ilk = next((i for i, p in enumerate(ad) if p[:1].isupper()), None)
    if ilk is None:
        return None
    return f"{kok}/{'/'.join(ad[:ilk])}/{m.group(2)}"


def sade(kare):
    ad = kare.split("(")[0].removeprefix(UYGULAMA)
    ad = re.sub(r"\$r8\$lambda\$[\w-]+|access\$|\$lambda.*|-[\w]{7}$", "", ad)
    return re.sub(r"\$\d+", "", ad).replace(".invokeSuspend", "").replace(".invoke", "")


def imza(tur, sinif, ks):
    bizim = [sade(k) for k in ks if k.startswith(UYGULAMA)]
    ozet = list(dict.fromkeys(bizim))[:3] or [k.split("(")[0] for k in ks[:4]]
    return hashlib.sha256("|".join([tur, sinif, *ozet]).encode()).hexdigest()[:16]


def grupla(raporlar):
    """Aynı hatayı bir araya toplar. Dönüş: ({imza: hata}, {neden: sayı})."""
    gruplar, atlanan = {}, {}
    def atla(n):
        atlanan[n] = atlanan.get(n, 0) + 1
    for r in raporlar:
        taraf = "play" if r.get("app") == "play" else "apk"
        if r.get("kind") not in TURLER or not SURUM.match(str(r.get("v", ""))):
            atla("bicim"); continue
        if sanal(r):
            atla("sanal"); continue
        sinif, ks = cozumle(str(r.get("trace", "")))
        if not ks:
            atla("yigin_yok"); continue
        i = imza(r["kind"], sinif, ks)
        g = gruplar.setdefault(i, {"imza": i, "tur": r["kind"], "sinif": sinif, "kareler": ks, "surumler": [], "adet": 0, "taraflar": [], "son": ""})
        adet = max(1, min(int(r.get("adet", 1)), 9999))
        g["adet"] += adet
        if r["v"] not in g["surumler"]:
            g["surumler"].append(r["v"])
        if taraf not in g["taraflar"]:
            g["taraflar"].append(taraf)
        if r.get("got", "") >= g["son"]:
            g["son"], g["kareler"] = r.get("got", ""), ks  # en yeni raporun satır numaraları en doğrusudur
    for g in gruplar.values():
        g["surumler"].sort(key=lambda v: int(v.split(".")[-1]))
        g["surumler"] = g["surumler"][-12:]
    return gruplar, atlanan


def no(surum):
    return int(surum.split(".")[-1])


def ilgili(hata, depo, taban, taraf):
    """Hata bugünkü kodda hâlâ geçerli olabilir mi? Dönüş: None (evet) ya da neden atlandığı."""
    kok = f"{'play' if taraf == 'play' else 'app'}/src/main/java"
    dosyalar = list(dict.fromkeys(d for d in (dosya(k, kok) for k in hata["kareler"]) if d))
    dosyalar = [d for d in dosyalar if git(depo, "cat-file", "-e", f"{taban}:{d}", tamam=(0, 1, 128)).returncode == 0]
    if not dosyalar:
        return "yeri_belirsiz"
    etiket = ("play-v" if taraf == "play" else "v") + hata["surumler"][-1]
    if git(depo, "rev-parse", "-q", "--verify", f"refs/tags/{etiket}", tamam=(0, 1)).returncode:
        return None if taraf == "play" else "eski_surum"
    # Hatanın yeri o sürümden beri değişmişse düzelmiş olabilir; yeni sürümden rapor gelirse yeniden ele alınır
    degisti = git(depo, "diff", "--quiet", etiket, taban, "--", dosyalar[0], tamam=(0, 1)).returncode
    return "sonra_degisti" if degisti else None


def sec(gruplar, gecmis, depo, taban, en_cok=2):
    """Bu gece ele alınacak hatalar. gecmis: önceki gecelerin kaydı. Dönüş: (secilen, {neden: sayı})."""
    secilen, kalan = [], {}
    for g in sorted(gruplar.values(), key=lambda g: (g["tur"] != "cokme", -g["adet"], g["imza"])):
        e = gecmis.get(g["imza"], {})
        taraf = "apk" if "apk" in g["taraflar"] else "play"
        if e.get("durum") == "duzeltildi" and no(g["surumler"][-1]) < e.get("surum", 0):
            n = "duzeltilmisti"
        elif e.get("deneme", 0) >= 3 and e.get("son_surum") == g["surumler"][-1]:
            n = "uc_kez_denendi"
        elif not taban.get(taraf):
            n = "taban_yok"
        else:
            n = ilgili(g, depo, taban[taraf], taraf) or ("sirada" if len(secilen) >= en_cok else None)
        if n:
            kalan[n] = kalan.get(n, 0) + 1
        else:
            secilen.append({**g, "taraf": taraf})
    return secilen, kalan
