"""APEX'in her gece 03:00'te çalıştırdığı F TV hata bakımı (.github/workflows/apex-gece.yml). Üç iş, üç ayrı yetki:
  topla    : raporları okur, gruplar, APEX'e düzelttirir, sınırları ve derlemeyi denetler. Depoya yazamaz.
  yayinla  : düzeltmeyi dala koyar, sanal TV ve telefon denemelerini bekler; geçerse main'e alır, sürümü çıkarır. Uygulama kodunu çalıştırmaz.
  sonuc    : gecenin tek paragraflık özetini APEX'in okuduğu yere yazar.
Rapor yoksa ya da ele alınacak hata yoksa hiçbir dosya değişmez."""
import datetime as dt
import json
import os
import pathlib
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import kapi, play, rapor  # noqa: E402

DEPO = "FatihKoc81/F_TV"
APEX = os.environ.get("APEX_URL", "https://apex-oknl.onrender.com")
ALICI = "https://ftv-rapor.fatihkoc7.workers.dev/gece"
KOK = pathlib.Path(os.environ.get("GITHUB_WORKSPACE", ".")).resolve()
IS = pathlib.Path(os.environ.get("GECE_KLASOR", "/tmp/gece"))
DENEME = os.environ.get("DENEME") == "true"
TR = dt.timezone(dt.timedelta(hours=3))
TUR_ADI = {"cokme": "çökme", "donma": "donma", "acilis": "açılış sorunu"}


class Dur(Exception):
    """Gece işi burada durur; mesaj özete yazılır."""


def yaz(*a):
    print(dt.datetime.now(TR).strftime("%H:%M:%S"), *a, flush=True)


def kaydet(ad, v):
    IS.mkdir(parents=True, exist_ok=True)
    (IS / ad).write_text(v if isinstance(v, str) else json.dumps(v, ensure_ascii=False, indent=1))


def yukle(ad, yoksa=None):
    p = IS / ad
    return json.loads(p.read_text()) if p.exists() else yoksa


def kimlik():
    """Bu işin GitHub imzalı kısa ömürlü kimliği; her istekte yenisi alınır."""
    r = urllib.request.Request(os.environ["ACTIONS_ID_TOKEN_REQUEST_URL"] + "&audience=apex-ftv-gece", headers={"Authorization": "bearer " + os.environ["ACTIONS_ID_TOKEN_REQUEST_TOKEN"]})
    with urllib.request.urlopen(r, timeout=30) as c:
        return json.load(c)["value"]


def http(yontem, url, veri=None, sure=60, ham=False):
    """(durum kodu, gövde). Ağ hatasında kod 0 döner."""
    r = urllib.request.Request(url, data=None if veri is None else json.dumps(veri).encode(), method=yontem,
                               headers={"Authorization": "Bearer " + kimlik(), "Content-Type": "application/json", "User-Agent": "ftv-gece"})
    try:
        with urllib.request.urlopen(r, timeout=sure) as c:
            t = c.read()
            return c.status, t if ham else json.loads(t)
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read())
        except ValueError:
            return e.code, {}
    except (urllib.error.URLError, TimeoutError, ConnectionError, ValueError):
        return 0, {}


def israrla(yontem, url, veri=None, sure=60, ham=False, kez=6, ara=20):
    for n in range(kez):
        k, v = http(yontem, url, veri, sure, ham)
        if k and k not in (502, 503, 504, 429):
            break
        # Kesin cevaplar (denetlenemedi gibi) beklemeyle değişmez
        if k == 503 and isinstance(v, dict) and v.get("error") in ("denetlenemedi", "ucretsiz_model_yok", "antigravity_not_ready"):
            break
        if n < kez - 1:
            time.sleep(ara)
    return k, v


def gh(*a, tamam=True):
    r = subprocess.run(["gh", *a], capture_output=True, text=True)
    if tamam and r.returncode:
        raise RuntimeError("gh " + " ".join(a[:3]) + ": " + r.stderr.strip()[-300:])
    return r.stdout


def git(*a, tamam=(0,)):
    return rapor.git(KOK, *a, tamam=tamam)


def etiketler(oruntu):
    """Etiket numaraları: {numara: etiket}."""
    out = {}
    for e in git("tag", "-l").stdout.split():
        m = re.fullmatch(oruntu, e)
        if m:
            out[int(m.group(1))] = e
    return out


def sha(ref):
    return git("rev-parse", ref + "^{commit}").stdout.strip()


# ---------------------------------------------------------------- topla

def bekle_uc():
    """GitHub zamanlayıcısı gecikebildiği için iş erken başlar ve 03:00'ü (İstanbul) burada bekler."""
    an = dt.datetime.now(TR)
    hedef = an.replace(hour=3, minute=0, second=0, microsecond=0)
    if an.hour >= 12:
        hedef += dt.timedelta(days=1)
    kalan = (hedef - an).total_seconds()
    if 0 < kalan < 5400:
        yaz(f"03:00 bekleniyor ({kalan / 60:.0f} dk)")
        time.sleep(kalan)


def duzelt(h, taban, sira):
    """APEX'e bir hatayı düzelttirir. Dönüş: kayıt (fark ya da neden)."""
    kok = f"{'play' if h['taraf'] == 'play' else 'app'}/src/main/java"
    k = {"imza": h["imza"], "taraf": h["taraf"], "tur": h["tur"], "adet": h["adet"], "surumler": h["surumler"], "yer": yer(h), "durum": "duzeltilemedi", "neden": "", "aciklama": ""}
    veri = {"tur": h["tur"], "sinif": h["sinif"], "kareler": h["kareler"], "surumler": h["surumler"], "adet": h["adet"]}
    kos = f"gece-{os.environ.get('GITHUB_RUN_ID', '0')}-{os.environ.get('GITHUB_RUN_ATTEMPT', '1')}-{h['imza']}"
    emir = {"istek": kos + "-1", "taban": taban, "taraf": h["taraf"], "hata": veri}
    try:
        for tur in (1, 2):
            no = emir_ver(emir)
            veri_zip = emir_bekle(no)
            yeni, neden = kapi.zipten(veri_zip, kok)
            k["aciklama"] = kapi.temiz(neden)
            if not yeni or neden.strip().upper().startswith("BULUNAMADI"):
                raise kapi.Reddedildi("nedeni koddan kesin bulunamadı")
            git("checkout", "-q", "--force", "--detach", taban)
            for yol, metin in yeni.items():
                p = KOK / yol
                if not p.is_file() or p.is_symlink():
                    raise kapi.Reddedildi("dosya eklenmiş ya da silinmiş")
                eski = p.read_bytes()
                metin = metin.replace("\r\n", "\n")
                p.write_text(metin.replace("\n", "\r\n") if b"\r\n" in eski else metin)
            fark = git("diff", "--no-color", "--no-ext-diff", taban).stdout
            kapi.denetle(fark, kok)
            hatalar = derle(h["taraf"])
            if not hatalar:
                break
            if tur == 2 or not hatalar[0]:
                raise kapi.Reddedildi("düzeltme derlenmedi")
            yaz("derlenmedi, bir kez daha isteniyor")
            emir = {"istek": kos + "-2", "devam": no, "derleme": hatalar}
        kod, v = israrla("POST", APEX + "/owner-test/ftv-gece/denetim", {"hata": veri, "fark": fark}, 200)
        if kod != 200:
            raise kapi.Reddedildi("bağımsız denetim yapılamadı")
        if v.get("uygun") is not True:
            raise kapi.Reddedildi("bağımsız denetim uygun bulmadı: " + kapi.temiz(v.get("neden", ""), 160))
        k.update(durum="hazir", neden="", fark=f"fark-{sira}.patch")
        kaydet(k["fark"], fark)
    except kapi.Reddedildi as e:
        k["neden"] = str(e)
    finally:
        git("checkout", "-q", "--force", "--detach", taban)
        git("clean", "-fdq", "--", "app/src", "play/src")
    yaz(k["yer"], "→", k["durum"], k["neden"])
    return k


def yer(h):
    ilk = next((x for x in h["kareler"] if x.startswith(rapor.UYGULAMA)), h["kareler"][0])
    m = re.search(r"\(([\w-]+)\.kt", ilk)
    return m.group(1) if m else rapor.sade(ilk)


def emir_ver(emir):
    son = time.time() + 40 * 60
    while True:
        kod, v = israrla("POST", APEX + "/owner-test/ftv-gece/emir", emir, 120)
        if kod in (200, 201, 202) and v.get("id"):
            return v["id"]
        hata = v.get("error", "")
        # Sahibin kendi emri sürüyorsa o bitene kadar beklenir
        if hata in ("antigravity_active_job", "antigravity_cannot_continue") and time.time() < son:
            time.sleep(60)
            continue
        if kod in (0, 502, 503, 504) and hata != "antigravity_not_ready":
            raise Dur("APEX sunucusuna ulaşılamadı")
        if kod in (401, 404):
            raise Dur("APEX sunucusu bu işi henüz tanımıyor")
        raise Dur({"antigravity_daily_limit": "Bu gecenin düzeltme hakkı doldu", "antigravity_quota": "Ücretsiz yapay zeka sınırı doldu"}.get(hata, "Ücretsiz yapay zeka işi kabul etmedi"))


def emir_bekle(no):
    son, kopuk = time.time() + 100 * 60, 0
    while time.time() < son:
        time.sleep(20)
        kod, v = israrla("GET", f"{APEX}/owner-test/ftv-gece/emir/{no}")
        d = v.get("durum") if kod == 200 else None
        kopuk = 0 if d else kopuk + 1
        if kopuk >= 5:
            raise Dur("APEX sunucusuyla bağlantı koptu")
        if d == "completed":
            kod, veri = israrla("GET", f"{APEX}/owner-test/ftv-gece/emir/{no}/dosya", ham=True)
            if kod != 200:
                raise kapi.Reddedildi("düzeltme dosyası gelmedi")
            return veri
        if d in ("failed", "cancelled", "incomplete", "unknown_start"):
            if v.get("hata") == "antigravity_quota":
                raise Dur("Ücretsiz yapay zeka sınırı doldu")
            raise kapi.Reddedildi("yapay zeka işi bitiremedi")
    raise kapi.Reddedildi("yapay zeka işi süresinde bitiremedi")


def derle(taraf):
    """Yalnız derler (uygulama kodu çalışmaz). Hata yoksa [], varsa derleyici satırları ([''] = satır okunamadı)."""
    if os.environ.get("DERLEME_YOK") == "true":  # yalnız yerel deneme
        return []
    ortam = {k: v for k, v in os.environ.items() if not re.search(r"TOKEN|HIZMET|SECRET|PASSWORD", k)}
    komut = ["bash", "./gradlew", "--no-daemon", "--max-workers=2", *(["-p", "play", "compileDebugKotlin"] if taraf == "play" else [":app:compileFtvDebugKotlin", ":app:compileIbrahimDebugKotlin"])]
    r = subprocess.run(komut, cwd=KOK, env=ortam, capture_output=True, text=True)
    if not r.returncode:
        return []
    satir = []
    for s in (r.stdout + r.stderr).splitlines():
        m = re.match(r"e: (?:file://)?\S*?/((?:app|play)/src/main/java/[\w/.-]+\.kt):(\d+):(\d+):? (.+)", s)
        if m and len(satir) < 12:
            satir.append(f"{m.group(1)}:{m.group(2)}:{m.group(3)} {kapi.temiz(m.group(4), 200)}")
    if not satir:
        print(r.stdout[-3000:], r.stderr[-3000:])
    return satir or [""]


def topla():
    if os.environ.get("GITHUB_EVENT_NAME") == "schedule":
        bekle_uc()
    IS.mkdir(parents=True, exist_ok=True)
    s = {"gece": dt.datetime.now(TR).strftime("%Y-%m-%d"), "basladi": dt.datetime.now(TR).isoformat(timespec="minutes"), "durum": "calisiyor", "ozet": "", "hatalar": [], "sayilar": {}, "play": "", "taban": {}}
    kod, v = israrla("GET", ALICI, sure=60, kez=9)
    if kod != 200:
        s.update(durum="hata", ozet="Hata raporlarına ulaşılamadı.")
        return kaydet("sonuc.json", s)
    onceki = v.get("durum") or {}
    kaydet("onceki.json", onceki)
    if not v.get("acik", True) and not DENEME:
        s.update(durum="kapali", ozet="")
        return kaydet("sonuc.json", s)
    if not DENEME:
        israrla("PUT", ALICI, {**onceki, "sonGece": s})
    raporlar = v.get("raporlar", [])
    ornek = os.environ.get("ORNEK", "")
    if ornek:
        raporlar = json.loads((KOK / "tools/gece/ornek" / ornek / "raporlar.json").read_text())
    try:
        h = play.hesap()
        s["play"] = "bekliyor" if h is None else "acik"
        if h and not ornek:
            pk = play.hatalar(h)
            raporlar += pk
            yaz("Play kaydı:", len(pk))
    except play.PlayHata as e:
        s["play"], s["play_not"] = "hata", str(e)
        yaz("Play okunamadı:", e)
    if s["play"] == "acik":
        try:
            canli, en_buyuk = play.canli(h)
            s["play_canli"], s["play_en_buyuk"] = canli, en_buyuk
        except play.PlayHata as e:
            s["play"], s["play_not"] = "hata", str(e)
    s["taban"] = {"apk": sha(os.environ.get("TABAN") or "origin/main")}
    if ornek:  # örnek raporların sürümü, denenen kodun kendisidir
        git("tag", "-f", "v1.0.99999", s["taban"]["apk"])
    p = etiketler(r"play-v1\.0\.(\d+)")
    if s["play"] == "acik" and p:
        s["taban"]["play"] = sha(p.get(s["play_canli"]) or p[max(p)])
    gruplar, atlanan = rapor.grupla(raporlar)
    secilen, kalan = rapor.sec(gruplar, {} if ornek else onceki.get("hatalar", {}), KOK, s["taban"])
    s["sayilar"] = {"rapor": len(raporlar), "grup": len(gruplar), "atlanan": atlanan, "kalan": kalan}
    # Nedeni raporda yazmayanlar yalnız geldikleri gece söylenir, her gece yinelenmez
    dun = (dt.datetime.now(dt.timezone.utc) - dt.timedelta(hours=26)).strftime("%Y-%m-%dT%H")
    s["belirsiz"] = sum(1 for g in gruplar.values() if g["son"] >= dun and rapor.sec({g["imza"]: g}, {}, KOK, s["taban"])[1].get("yeri_belirsiz")) \
        + sum(1 for r in raporlar if r.get("kind") == "acilis" and str(r.get("got", "")) >= dun and not rapor.sanal(r))
    yaz("Raporlar:", json.dumps(s["sayilar"], ensure_ascii=False), "ele alınan:", [yer(x) for x in secilen])
    try:
        ilk = time.time()
        for i, x in enumerate(secilen):
            if time.time() - ilk > 100 * 60:
                raise Dur("Bu gece süre yetmedi")
            s["hatalar"].append(duzelt(x, s["taban"][x["taraf"]], i))
            kaydet("sonuc.json", s)
    except Dur as e:
        s["durdu"] = str(e)
        yaz("Durdu:", e)
    finally:
        git("checkout", "-q", "--force", "--detach", s["taban"]["apk"])
    s["durum"] = "hazir" if any(x["durum"] == "hazir" for x in s["hatalar"]) else "bitti"
    kaydet("sonuc.json", s)


# ---------------------------------------------------------------- yayinla

def is_akisi(dosya, dal, commit, dakika):
    """Bir iş akışını dalda başlatır, biter bitmez sonucunu verir. Sanal cihaz takılırsa yalnız düşen işler bir kez yinelenir."""
    basla = dt.datetime.now(dt.timezone.utc) - dt.timedelta(minutes=1)
    gh("api", "-X", "POST", f"repos/{DEPO}/actions/workflows/{dosya}/dispatches", "-f", "ref=" + dal)
    no, son, deneme = None, time.time() + dakika * 60, 1
    while time.time() < son:
        time.sleep(30)
        if no is None:
            v = json.loads(gh("api", f"repos/{DEPO}/actions/workflows/{dosya}/runs?event=workflow_dispatch&head_sha={commit}&per_page=10", tamam=False) or "{}")
            for r in v.get("workflow_runs", []):
                if dt.datetime.fromisoformat(r["created_at"].replace("Z", "+00:00")) >= basla:
                    no = r["id"]
                    yaz(dosya, r["html_url"])
            continue
        r = json.loads(gh("api", f"repos/{DEPO}/actions/runs/{no}", tamam=False) or "{}")
        if r.get("status") != "completed" or r.get("run_attempt", 1) < deneme:
            continue
        if r["conclusion"] == "success":
            return True
        if deneme > 1 or r["conclusion"] not in ("failure", "timed_out"):
            return False
        yaz(dosya, "düştü; düşen işler bir kez yineleniyor")
        gh("api", "-X", "POST", f"repos/{DEPO}/actions/runs/{no}/rerun-failed-jobs")
        deneme = r.get("run_attempt", 1) + 1
    return False


def uygula(yama, ayni_kok, kok):
    """Yamayı çalışma ağacına uygular; öteki uygulamanın aynı dosyasına da taşınabilir. Uymazsa False."""
    metin = (IS / yama).read_text()
    if ayni_kok != kok:
        metin = metin.replace(ayni_kok + "/", kok + "/")
    r = subprocess.run(["git", "-C", str(KOK), "apply", "--index", "-"], input=metin, capture_output=True, text=True)
    return r.returncode == 0


def isle(ileti):
    git("-c", "user.name=APEX gece", "-c", "user.email=41898282+github-actions[bot]@users.noreply.github.com", "commit", "-qm", ileti)
    return sha("HEAD")


def gonder(commit, dal):
    git("push", "-q", "origin", f"{commit}:refs/heads/{dal}")


def iletisi(xs):
    return "Gece bakımı: " + "; ".join(f"{x['yer']} {TUR_ADI[x['tur']]}" for x in xs) + "\n\n" + "\n".join(x["aciklama"] for x in xs if x["aciklama"])


def yayinla_apk(s, xs):
    taban = s["taban"]["apk"]
    git("checkout", "-q", "--force", "--detach", taban)
    alinan = []
    for x in xs:
        kaynak = f"{'play' if x['taraf'] == 'play' else 'app'}/src/main/java"
        if uygula(x["fark"], kaynak, "app/src/main/java"):
            alinan.append(x)
        elif x["taraf"] == "apk":
            x.update(durum="duzeltilemedi", neden="aynı geceki öteki düzeltmeyle çakıştı")
    if not alinan:
        return
    c, dal = isle(iletisi(alinan)), f"apex/gece-{s['gece']}-{os.environ['GITHUB_RUN_ID']}"
    gonder(c, dal)
    def dustu(neden, **ek):
        for x in alinan:
            x.update(durum="duzeltilemedi", neden=neden, **ek)
    if not is_akisi("iki-uygulama.yml", dal, c, 130):
        return dustu("sanal TV ve telefon denemesinden geçmedi")
    if DENEME:
        for x in alinan:
            x["durum"] = "denendi"
        s["apk"] = "deneme"
        return
    git("fetch", "-q", "origin", "main")
    if sha("origin/main") != taban:
        return dustu("bu sırada uygulamaya başka bir değişiklik geldi, yarın gece yeniden denenecek", ertelendi=True)
    if durduruldu():
        return dustu("APEX'ten durdurulduğu için yayınlanmadı", ertelendi=True)
    gonder(c, "main")
    s["commit"] = c
    kaydet("sonuc.json", s)
    if not is_akisi("build.yml", "main", c, 100):
        # Sürüm çıkmadıysa kod da main'de kalmaz; yoksa sonraki sürüme denenmemiş gibi karışır
        git("fetch", "-q", "origin", "main")
        if sha("origin/main") == c and not surum_no(c):
            git("-c", "user.name=APEX gece", "-c", "user.email=41898282+github-actions[bot]@users.noreply.github.com", "revert", "--no-edit", c)
            gonder(sha("HEAD"), "main")
        if not surum_no(c):
            return dustu("yayın öncesi son açılış denemesinden geçmedi, geri alındı")
    n = surum_no(c)
    for x in alinan:
        x.update(durum="yayinlandi", surum=n)
    s["apk"] = f"1.0.{n}"


def durduruldu():
    """Bakım sürerken APEX'ten Durdur'a basıldıysa hiçbir şey yayınlanmaz. Okunamazsa da yayınlanmaz."""
    kod, v = israrla("GET", ALICI, kez=9)
    return kod != 200 or not v.get("acik", True)


def surum_no(commit):
    """Bu koddan yayınlanan sürüm: iki uygulama da çıktıysa numarası."""
    git("fetch", "-q", "--tags", "--force", "origin")
    iki = [{n for n, e in etiketler(o).items() if sha(e) == commit} for o in (r"v1\.0\.(\d+)", r"ibrahim-v1\.0\.(\d+)")]
    ortak = iki[0] & iki[1]
    return max(ortak) if ortak else None


def yayinla_play(s, xs):
    h = play.hesap()
    if h is None or not s["taban"].get("play") or s["play"] != "acik":
        return
    taban = s["taban"]["play"]
    git("checkout", "-q", "--force", "--detach", taban)
    alinan = [x for x in xs if uygula(x["fark"], f"{'play' if x['taraf'] == 'play' else 'app'}/src/main/java", "play/src/main/java")]
    if not alinan:
        s["play_not"] = "düzeltme Play'deki sürümün koduna uymadı"
        return
    n = max([s["play_en_buyuk"], *etiketler(r"play-v1\.0\.(\d+)")]) + 1
    b = KOK / "play/build.gradle.kts"
    t = b.read_text()
    t, a1 = re.subn(r'(ftvVersionCode"\)\.orNull\?\.toInt\(\) \?: )\d+', rf"\g<1>{n}", t)
    t, a2 = re.subn(r'(ftvVersionName"\)\.orNull \?: ")1\.0\.\d+"', rf'\g<1>1.0.{n}"', t)
    if (a1, a2) != (1, 1):
        s["play_not"] = "Play sürüm numarası yazılamadı"
        return
    b.write_text(t)
    git("add", "play/build.gradle.kts")
    c, dal = isle(f"Play 1.0.{n}: " + iletisi(alinan)), f"apex/gece-play-{n}-{os.environ['GITHUB_RUN_ID']}"
    gonder(c, dal)
    if DENEME:
        s["play_not"] = "deneme: paket çıkarılmadı"
        return
    if durduruldu():
        s["play_not"] = "APEX'ten durdurulduğu için yüklenmedi"
        return
    if not is_akisi("play-aab.yml", dal, c, 110):
        s["play_not"] = "Play paketi denemelerden geçmedi, yüklenmedi"
        return
    aab = f"F-TV-1.0.{n}-PLAY.aab"
    gh("release", "download", f"play-v1.0.{n}", "-p", aab, "-D", str(IS), "--clobber", "-R", DEPO)
    if durduruldu():
        s["play_not"] = "APEX'ten durdurulduğu için yüklenmedi"
        return
    s["play_surum"], s["play_not"] = f"1.0.{n}", play.yayinla(h, IS / aab, n)
    for x in alinan:
        if x["durum"] != "yayinlandi":
            x["durum"], x["surum"] = "yayinlandi", n


def yayinla():
    s = yukle("sonuc.json")
    xs = [x for x in s["hatalar"] if x["durum"] == "hazir"]
    try:
        yayinla_apk(s, xs)
        kaydet("sonuc.json", s)
        iyi = [x for x in xs if x["durum"] in ("yayinlandi", "denendi") or (x["taraf"] == "play" and x["durum"] == "hazir")]
        if iyi:
            yayinla_play(s, iyi)
    except play.PlayHata as e:
        s["play_not"] = f"Play'e yüklenemedi ({e})"
    finally:
        # Adım beklenmedik biçimde bozulsa bile yayınlanmış sürüm "yayınlanmadı" diye yazılmaz
        if s.get("commit") and not s.get("apk") and surum_no(s["commit"]):
            s["apk"] = f"1.0.{surum_no(s['commit'])}"
            for x in xs:
                if x["durum"] == "hazir":
                    x.update(durum="yayinlandi", surum=surum_no(s["commit"]))
        for x in xs:
            if x["durum"] == "hazir":
                x.update(durum="duzeltilemedi", neden=x["neden"] or "yayın adımı tamamlanamadı")
        s["durum"] = "bitti"
        kaydet("sonuc.json", s)


# ---------------------------------------------------------------- sonuc

def ozetle(s):
    """Sahibin telefonda okuyacağı birkaç kısa cümle."""
    if s["durum"] == "kapali":
        return ""
    if s.get("ozet"):
        return s["ozet"]
    c, x = [], s["hatalar"]
    iyi = [h for h in x if h["durum"] in ("yayinlandi", "denendi")]
    kotu = [h for h in x if h["durum"] not in ("yayinlandi", "denendi")]
    if iyi:
        neler = ", ".join(f"{h['yer']} ekranında {TUR_ADI[h['tur']]}" for h in iyi)
        if DENEME:
            c.append(f"Deneme: {len(iyi)} hata düzeltildi ve denemelerden geçti, yayınlanmadı ({neler}).")
        else:
            c.append(f"{len(iyi)} hata düzeldi ({neler}).")
        if s.get("apk") not in (None, "deneme"):
            c.append(f"F TV ve İBRAHİM {s['apk']} yayında.")
        if s.get("play_surum"):
            c.append(f"Play sürümü {s['play_surum']}: {s['play_not']}.")
    for h in kotu:
        c.append(f"{h['yer']} ekranındaki {TUR_ADI[h['tur']]} düzeltilemedi: {h['neden']}. Bunun için sürüm çıkmadı.")
    if s.get("durdu"):
        c.append(s["durdu"] + "; kalan hatalar yarın gece yeniden denenecek.")
    if not c:
        n = s.get("belirsiz", 0)
        c.append("Yeni hata yok, hiçbir şey değişmedi." if not n else f"Düzeltilebilecek hata yok, hiçbir şey değişmedi. {n} yeni raporda hatanın yeri yazmıyor.")
    if s.get("play_not") and not s.get("play_surum"):
        c.append("Play: " + s["play_not"] + ".")
    return " ".join(c)


def birlestir(onceki, s):
    """Önceki gecelerin kaydına bu geceyi ekler; aynı hata üç kez boşuna denenmesin, düzelen yeniden ele alınmasın."""
    hatalar = dict(onceki.get("hatalar", {}))
    for x in s["hatalar"]:
        e = dict(hatalar.get(x["imza"], {}))
        e.update(yer=x["yer"], tur=x["tur"], son=s["gece"], son_surum=x["surumler"][-1])
        if x["durum"] == "yayinlandi":
            e.update(durum="duzeltildi", surum=x["surum"], deneme=0, neden=x["aciklama"])
        else:
            e.update(durum="acik", deneme=(e.get("deneme", 0) if e.get("durum") != "duzeltildi" else 0) + (0 if x.get("ertelendi") else 1), neden=x["neden"])
        hatalar[x["imza"]] = e
    if len(hatalar) > 200:
        hatalar = dict(sorted(hatalar.items(), key=lambda kv: kv[1].get("son", ""))[-200:])
    kisa = {k: s.get(k) for k in ("gece", "basladi", "bitti", "durum", "ozet", "apk", "play", "play_surum", "calisma") if s.get(k)}
    kisa["hatalar"] = [{k: x.get(k) for k in ("yer", "tur", "adet", "durum", "neden", "aciklama", "surum") if x.get(k)} for x in s["hatalar"]]
    return {"sonGece": kisa, "gecmis": ([kisa] + [g for g in onceki.get("gecmis", []) if g.get("gece") != s["gece"]])[:14], "hatalar": hatalar}


def sonuc():
    s = yukle("sonuc.json") or {"gece": dt.datetime.now(TR).strftime("%Y-%m-%d"), "durum": "hata", "ozet": "Gece bakımı başlayamadı.", "hatalar": [], "sayilar": {}, "play": ""}
    if s["durum"] == "kapali":
        return yaz("Gece bakımı kapalı; hiçbir şey yapılmadı.")
    if s["durum"] in ("calisiyor", "hazir"):  # önceki iş yarıda kesildi
        s.update(durum="hata", ozet="Gece bakımı yarıda kaldı" + (f"; F TV ve İBRAHİM {s['apk']} yayında." if s.get("apk") not in (None, "deneme") else ", yeni sürüm çıktığı doğrulanamadı." if s.get("commit") else "; yayınlanan bir şey yok."))
    s["bitti"] = dt.datetime.now(TR).isoformat(timespec="minutes")
    s["calisma"] = f"https://github.com/{DEPO}/actions/runs/{os.environ.get('GITHUB_RUN_ID', '')}"
    s["ozet"] = ozetle(s)
    yaz("ÖZET:", s["ozet"])
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as f:
            f.write(s["ozet"] + "\n")
    if DENEME:
        return kaydet("birlesik.json", birlestir(yukle("onceki.json", {}), s))
    kod, _ = israrla("PUT", ALICI, birlestir(yukle("onceki.json", {}), s), kez=9)
    if kod != 200:
        raise SystemExit("Sonuç APEX'in okuduğu yere yazılamadı")


if __name__ == "__main__":
    {"topla": topla, "yayinla": yayinla, "sonuc": sonuc}[sys.argv[1]]()
