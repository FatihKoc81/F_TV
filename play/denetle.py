"""Play paketi denetimi: kimlik, sürüm, izinler; içinde hazır yayın, test dosyası ya da imza yok. Kullanım: denetle.py KOD AD"""
import pathlib
import sys
import xml.etree.ElementTree as ET
import zipfile

code, name = sys.argv[1:3]
ns = "{http://schemas.android.com/apk/res/android}"
manifests = list(pathlib.Path("play/build/intermediates").glob("merged_manifest/release/**/AndroidManifest.xml"))
assert manifests, "Birleşik yayın manifesti yok"
for m in manifests:
    root = ET.parse(m).getroot()
    app = root.find("application")
    assert root.attrib["package"] == "com.fatihkoc.ftvplayer"
    assert (root.attrib[ns + "versionCode"], root.attrib[ns + "versionName"]) == (code, name), root.attrib
    assert root.find("uses-sdk").attrib[ns + "minSdkVersion"] == "24"
    assert root.find("uses-sdk").attrib[ns + "targetSdkVersion"] == "36"
    assert app.attrib[ns + "usesCleartextTraffic"] == "true"  # yalnız kimlik bilgisi içermeyen halka açık HTTP listeleri / yayınlar; ağ geçidi bunu denetler
    assert ns + "networkSecurityConfig" not in app.attrib, "Test ağ ayarı yayın paketine girmiş"
    assert app.attrib.get(ns + "debuggable", "false") == "false"
    assert app.attrib[ns + "allowBackup"] == "false"
    assert app.attrib[ns + "banner"] == "@drawable/tv_launcher_banner"
    assert any(x.attrib[ns + "name"] == "android.intent.category.LEANBACK_LAUNCHER" for x in app.findall(".//intent-filter/category"))
    optional = {x.attrib[ns + "name"] for x in root.findall("uses-feature") if x.attrib.get(ns + "required") == "false"}
    assert {"android.software.leanback", "android.hardware.touchscreen"} <= optional
    banned = {"android.permission.REQUEST_INSTALL_PACKAGES", "android.permission.RECORD_AUDIO"}
    assert not banned.intersection(x.attrib.get(ns + "name") for x in root.findall("uses-permission"))
bundles = list(pathlib.Path("play/build/outputs/bundle/release").glob("*.aab"))
assert len(bundles) == 1, bundles
with zipfile.ZipFile(bundles[0]) as z:
    names = z.namelist()
assert "base/manifest/AndroidManifest.xml" in names
bad = [n for n in names if n.startswith("base/assets/") and n.lower().endswith((".m3u", ".m3u8", ".mp4", ".sqlite", ".db"))]
bad += [n for n in names if "fixture-tls.p12" in n or "fixture_ca" in n or "fixture_debug_network_security" in n or "test_network_security_config" in n]
assert not bad, bad
assert not any(n.startswith("META-INF/") and n.upper().endswith((".RSA", ".DSA", ".EC", ".SF")) for n in names), "Paket imzasız olmalıydı"
print(f"Paket doğru: com.fatihkoc.ftvplayer {name} ({code})")
