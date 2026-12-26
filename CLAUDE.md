# CLAUDE.md

> Depo haritası (hangi iş hangi depoda; F TV ≠ F-SPEED): https://github.com/FatihKoc81/APEX/blob/main/docs/DEPO-HARITASI.md

## DOĞRUDAN UYGULAMA (sahip kararı 2026-12-02, tüm depolar için kalıcı)

- Testlerden geçen her değişiklik doğrudan varsayılan dala (`main`) birleştirilir ve gönderilir.
- "Birleştireyim mi?", "main'e alayım mı?" gibi onay soruları sorulmaz; PR açılmaz (sahip ayrıca isterse açılır).
- Testler/derleme geçmezse birleştirilmez; hata düzeltilir, tekrar test edilir.

## İBRAHİM = F TV, TEK FARK EŞREF (sahip 2026-12-21, kalıcı; eski 2026-12-14 "ayrı hat" kuralının yerine)
- Sahibin sözü: "İbrahim'de Aksiyon sırasının ilk içeriği Eşref Tek kuralını asla değiştirme. Geri kalan her şey birebir aynı
  olsun bundan sonra. Sorma. İki uygulamaya da hep aynı güncellemeleri yap. Tek fark Eşref."
- Tek kaynak `main`. Her değişiklik yalnız `main`'e yapılır; `build.yml` her gönderimde F TV (`v1.0.N`, `F-TV.apk`) ve İBRAHİM
  (`ibrahim-v1.0.N`, `IBRAHIM.apk`) sürümlerini AYNI koddan birlikte derler, ikisini de açılış testinden geçirip yayınlar. Sormadan.
- `ibrahim` dalı yalnız aynadır: her başarılı main derlemesinden sonra main'e zorla eşitlenir. Oraya ayrıca değişiklik yapma.
- İki uygulama arasındaki TEK fark: `app/src/ibrahim/.../Brand.kt` (Aksiyon sırasının ilk içeriği Eşref; testi `app/src/testIbrahim`).
  F TV'de `app/src/ftv/.../Brand.kt` hiçbir şey yapmaz. Bunun dışında hiçbir İBRAHİM'e özel kod, ayar ya da dal eklenmez.
- Ürün çeşidi `ibrahim`: paket `com.iptvplayer.ibrahim`, ad "İBRAHİM", F TV ile yan yana kurulur. Metinlerde "F TV" yerine
  `BuildConfig.APP_NAME`. `Updater` İBRAHİM'de `BuildConfig.RELEASE_PREFIX` ("ibrahim-") ile kendi sürümünü seçer.
- Görev adları: `testFtvDebugUnitTest`, `testIbrahimDebugUnitTest`, `assembleFtvRelease`, `assembleIbrahimRelease`.

## AÇILIŞ KAPISI (sahip 2026-12-20: "Hiçbir güncellemeden sonra açılmama olayı asla bir daha olmasın") — kalıcı
- `build.yml`: her sürüm yayından önce Android TV öykünücüsünde (`tools/smoke-all.sh`) şu an yayındaki sürümün üstüne kurulur ve
  açılır, sonra aynı kodun debug APK'sı 12.000 filmlik sahte IPTV listesiyle açılır. Geçmezse yayınlanmaz. Bu adım kaldırılmaz,
  atlanmaz, `continue-on-error` yapılmaz; imza anahtarı ve artan versionCode bu testle denetlenir.
- Uygulamada hata ekranı yok; başarısız açılıştan sonra `StartupGuard` yeniden kurulabilen verileri kendiliğinden temizler
  (hesap, listeler, Listem, kaldığı yer silinmez).

## KALICI KURAL (sahip 2026-12-19) — F TV ve İBRAHİM
- Afişi (resmi) olmayan, yalnız yazıyla görünen film/dizi kartı hiçbir listede gösterilmez; afiş yüklenemezse de kart kaldırılır
  (`ui/NoPoster.kt`: `withPosters()`, `NoPoster.mark`). Canlı kanallar etkilenmez.
- Sıradaki seçili kart genişleyip geniş (kırpılmış) resme geçmez; afişin tamamı kalır (`ExpandRow`, `expanded = false`).

- "İçleri boş" (sahip fotoğrafı 2026-12-26): afişler `PosterArt` ile çizilir (`ui/Posters.kt`), kart hiçbir zaman boş durmaz. Tür sıralarının
  afişleri katalogdan (images.justwatch.com) gelir; IPTV filminin kendi afişi `Channel.logoAlt`'ta yedek durur, silinmez. Üst üste 4 afişi
  gelmeyen sunucu `HostHealth`'te kapalı sayılır: beklenmez, yedeği ya da cihazda kaydı olmayan kartlar tek seferde çıkar, sunucu dönünce döner.
  İnternet yokken ve hiçbir sunucudan afiş gelmediyse kart elenmez. Yeni resim eklerken `c.logo` doğrudan verilmez: `PosterArt` ya da
  `NoPoster.best(...)`. Deneme: `.github/workflows/afis-deneme.yml` (`tools/afis-deneme.py`: afiş sunucusu takılı / kapalı / geri dönüyor).

## Donma/çökme raporları (sahip 2026-12-19)
- `Reporter.kt` raporları Cloudflare Worker `ftv-rapor` (https://ftv-rapor.fatihkoc7.workers.dev/r) → KV `FTV_RAPORLAR`'a gönderir
  (60 gün saklanır). Yalnız uygulama, sürüm, saat, yığın; adresler ve uzun sayılar silinir. Ekranda "fotoğrafını gönder" penceresi yok.
  Raporları okumak: Cloudflare API ile KV `FTV_RAPORLAR` anahtarlarını listele.
- Sanal cihazlar (GitHub denemeleri) rapor göndermez; rapora cihaz türü ("tv"/"telefon" ve Android sürümü) yazılır.
- GECE BAKIMI (sahip 2026-12-26: "Her gece 3te F TV apk'dan, Play Store'daki F TV'den de hata raporu alıp, düzeltip yayınlayacak şekilde
  Apexi geliştir"): `apex-gece.yml` 03:00'te raporu alır, APEX'e düzelttirir, denemelerden geçerse yayınlar (`tools/gece/README.md`).
  Çalıştığı sırada (03:00-08:00) main'e gönderim yapılırsa gece düzeltmesi yayınlanmaz, ertesi geceye kalır. `kapi.py`'deki sınırlar gevşetilmez.
- Sürüm numarasını `build.yml` "numara" işi etiketlerden hesaplar; elle artırılmaz.

## KALICI KURALLAR (sahip 2026-12-15: "Ne olursa olsun bunlar değişmesin") — F TV ve İBRAHİM
- Animasyon filmleri YALNIZ Animasyon sırasında ve Animasyon kategorisinde görünür; Aile, Komedi vb. hiçbir sırada görünmez.
  Kod: `MainViewModel.animationOnly` — `genreRows` sonunda ve `homeGenres` her atamada (kayıtlı ana sayfa dahil) çalışır.
- İBRAHİM'de Aksiyon sırasının ilk kartı her zaman Eşref'tir (`app/src/ibrahim/.../Brand.kt` `pinRows`); `homeGenres`
  her atamada ve Kategoriler sayfasında uygulanır. Bu iki kural hiçbir değişiklikle kaldırılmaz/atlanmaz.
  1.0.367'den beri kart yalnız katalogda gerçekten bulunan Eşref Tek'tir (uydurma yedek kart yok); ana sayfada çizilirken,
  Kategoriler'de ve kayıtlı ana sayfaya yazılırken uygulanır (kilit katalog gelmeden de ilk karttadır).

## TV ana sayfa şeridi ve kumandayla gezinme (sahip 2026-12-23)
- Büyük film kartının altında 8 eşit, geniş (yatay) film; sağda tek dar kutu, alt alta TOP / 1000 / TÜMÜ (`TopWideRow`, `topEightGeometry`).
- "Diziler'de aşağıya basınca ekran zıplıyor": gezinmeye kayıtlı olmayan sıra seçiliyken gecikmeli odak kurtarma sayfayı geri çekiyordu.
  `BrowsePage`'e eklenen her sıra `trackedRow` ya da `TrackedBlock` ile çizilir. Hiç afişi kalmayan sıra çizilmez.
- Test: `.github/workflows/tv-gezinme.yml` (Android TV öykünücüsü): `DownJumpProbe` zıplamayı, `TvPopulatedNavigationFixture` gezinmeyi ölçer.
- 1.0.351-1.0.357 main dışında (verify/ftv-personal-*) yayınlanmıştı; kaynağı 2026-12-23'te main'e alındı. Yayın yalnız main'den yapılır.

## Google Play sürümü (2026-12-23)
- `play/` ayrı uygulamadır (`com.fatihkoc.ftvplayer`); ayrıntı `play/README.md`, paket `.github/workflows/play-aab.yml`. Yalnız `play/` değişince
  mağaza dışı F TV ve İBRAHİM yeniden yayınlanmaz. Ana sayfa ve gezinme düzeltmeleri iki tarafa da yapılır.
- 1.0.370'in ana sayfası F TV Test 1.0.364 tasarımıdır (8 görünür, 20 film, sonda Tümünü izle, kompakt menü); `app/` hâlâ 1.0.362 tasarımında.
- HTTP ile giriş Play sürümünde açıktır (sahip 2026-12-23); uyarı ve "HTTP ile giriş yap" seçimi kaldırılmaz.

- Detay sayfası (sahip videosu 2026-12-24: "aşağı kayma sorununu düzelt"): üst bölümde bir düğme seçiliyken sayfa hep en üstte durur,
  bölümler sonradan gelse de kaymaz (`DetailsOverlay`: `headerSpec`, `wholeInView`). Denemesi: `TvPopulatedNavigationFixture` `details368`.
- Main'e almadan önce tam deneme: `.github/workflows/iki-uygulama.yml` (iki uygulama, yayındakinin üstüne, TV kumandası ve telefon; yayın yapmaz).

## Açılış hızı (sahip 2026-12-24: "açılış 20 saniye sürdü")
- Açılışta önce kayıtlı ana sayfa (`home2.bin`, `ChannelCodec`) gösterilir; liste okuma, katalog hesabı, güncelleme denetimi 1,5 sn sonra
  arka planda başlar. Büyük listeler Java serileştirmesiyle okunmaz, ad süzgeçleri regex'ten önce `Hints` ile elenir. Ana iş parçacığında
  tüm katalogu tarayan kod eklenmez. Ölçüm: `.github/workflows/acilis-olcum.yml`.
- Yayın açılamayınca neden sade Türkçe yazılır (`XtreamSource.explainDenial`), "Tekrar dene" düğmesi çıkar (`ErrorScreen`).

## F TV Test (sahibin telefonu, 2026-12-23)
- Sahibin telefonunda iki F TV var: **F TV Test** (`com.fatihkoc.ftvtest`) ve Play'den inen. `com.iptvplayer.app` APK'sı ikisinin de üstüne kurulmaz; telefon için F TV Test APK'sı verilir.
- F TV Test ayrı kod değildir: main + `-PtestApp`. `.github/workflows/ftv-test.yml` derler, `F_TV_TEST_*` anahtarıyla imzalar, telefonda ve TV'de eskisinin üstüne kurup açar, `ftv-test-v1.0.N` ön sürümü olarak yayınlar. İmza değişirse yayınlanmaz. HTTP girişi açık kalır.
