"""Yapay zekanın yazdığı düzeltmenin değişmez sınırları. Bu dosyayı yalnız insan değiştirir; düzeltme onu değiştiremez."""
import io
import pathlib
import re
import zipfile

EN_COK_DOSYA, EN_COK_SATIR = 3, 120
KORUNAN = {"Reporter.kt", "FreezeWatch.kt", "StartupGuard.kt", "Updater.kt", "Brand.kt", "BootReceiver.kt"}
# Eklenen satırlarda bulunamaz: ağ, dışarı veri, kod çalıştırma, gizli bilgi, dosya sistemi
YASAK = re.compile(r"https?:|wss?://|java\.net\.|javax\.net|okhttp|Socket|HttpURLConnection|URL\(|DownloadManager|WebView|evaluateJavascript|"
                   r"Runtime\.getRuntime|ProcessBuilder|\.exec\(|Class\.forName|java\.lang\.reflect|::class\.java\.(?:get|declared)|setAccessible|ClassLoader|System\.(?:load|getenv|getProperty|exit)|"
                   r"SmsManager|ContentResolver|contentResolver|getExternal|Environment\.|requestPermissions|java\.io\.|java\.nio\.|Base64|javax\.crypto|KeyStore|"
                   r"ClipboardManager|AccountManager|sendBroadcast|bindService|startService|password|sifre|şifre|credential|token|@Suppress", re.I)
# Sahibin kalıcı kuralları: bu adların geçtiği satır silinemez
KALICI = re.compile(r"animationOnly|withPosters|NoPoster|pinRows|trackedRow|TrackedBlock|headerSpec|wholeInView|Adult\.|unlockAdult|isAdult")


class Reddedildi(Exception):
    pass


def zipten(veri, kok):
    """sonuc.zip'ten yalnız izinli .kt dosyaları ve NEDEN.txt'yi okur."""
    out, neden = {}, ""
    try:
        z = zipfile.ZipFile(io.BytesIO(veri))
    except zipfile.BadZipFile:
        raise Reddedildi("dosya paketi bozuk")
    for i in z.infolist():
        ad = i.filename.replace("\\", "/")
        if i.is_dir():
            continue
        if i.file_size > 600_000 or (i.external_attr >> 28) == 0o12:
            raise Reddedildi("pakette izin verilmeyen dosya var")
        if pathlib.PurePosixPath(ad).name == "NEDEN.txt":
            neden = z.read(i).decode("utf-8", "replace")
            continue
        # Bazı paketler depo adıyla başlar (F_TV/app/...); yol kökten itibaren alınır
        b = ad.find(kok + "/")
        yol = ad[b:] if b >= 0 else ad
        if b < 0 or not yol.endswith(".kt") or ".." in pathlib.PurePosixPath(yol).parts or not re.fullmatch(r"[\w/.-]+", yol):
            raise Reddedildi("izinli klasörün dışında dosya değiştirilmiş")
        out[yol] = z.read(i).decode("utf-8")
    return out, neden


def temiz(metin, en_cok=300):
    """Yapay zekanın yazdığı açıklamayı tek satır, bağlantısız düz yazıya indirir."""
    metin = re.sub(r"https?:\S+|www\.\S+|[<>`*#|\[\]]", "", metin)
    return re.sub(r"\s+", " ", metin).strip()[:en_cok]


def denetle(fark, kok):
    """git diff çıktısını sınırlarla karşılaştırır; uymazsa Reddedildi."""
    dosyalar, artan, silinen = [], [], []
    for s in fark.splitlines():
        if s.startswith("diff --git "):
            m = re.fullmatch(r"diff --git a/(\S+) b/(\S+)", s)
            if not m or m.group(1) != m.group(2):
                raise Reddedildi("dosya adı değiştirilmiş")
            dosyalar.append(m.group(1))
        elif s.startswith(("new file", "deleted file", "rename ", "old mode", "new mode", "Binary ", "GIT binary")):
            raise Reddedildi("dosya eklenmiş ya da silinmiş")
        elif s.startswith("+") and not s.startswith("+++ "):
            artan.append(s[1:])
        elif s.startswith("-") and not s.startswith("--- "):
            silinen.append(s[1:])
    if not dosyalar:
        raise Reddedildi("değişiklik yok")
    if len(dosyalar) > EN_COK_DOSYA or len(artan) + len(silinen) > EN_COK_SATIR:
        raise Reddedildi(f"değişiklik çok büyük ({len(dosyalar)} dosya, {len(artan) + len(silinen)} satır)")
    for d in dosyalar:
        if not d.startswith(kok + "/") or not d.endswith(".kt"):
            raise Reddedildi("izinli klasörün dışında dosya değiştirilmiş")
        if pathlib.PurePosixPath(d).name in KORUNAN:
            raise Reddedildi("korunan dosyaya dokunulmuş")
    eski = "\n".join(silinen)
    for s in artan:
        m = YASAK.search(s)
        # Zaten var olan bir satır yalnız yer değiştirdiyse ya da düzenlendiyse yeni bir yetenek eklenmiş sayılmaz
        if m and m.group(0) not in eski:
            raise Reddedildi("izin verilmeyen bir çağrı eklenmiş")
    yeni = "\n".join(artan)
    for s in silinen:
        for m in KALICI.finditer(s):
            if yeni.count(m.group(0)) < eski.count(m.group(0)):
                raise Reddedildi("sahibin kalıcı kuralına ait satır silinmiş")
    if not any(re.sub(r"//.*|\s", "", s) for s in artan + silinen):
        raise Reddedildi("yalnız yorum değişmiş")
    return dosyalar
