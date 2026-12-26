# APEX gece bakımı

Sahip, 2026-12-26: "Her gece 3te F TV apk'dan, Play Store'daki F TV'den de hata raporu alıp, düzeltip yayınlayacak şekilde Apexi geliştir."

`.github/workflows/apex-gece.yml` her gece 03:00'te (İstanbul) çalışır:

1. **Raporlar:** F TV ve İBRAHİM'inkiler `ftv-rapor` alıcısından, Play'dekiler Google'ın kendi hata kaydından (Play Developer Reporting) okunur.
   Sanal cihazların raporları ve eski sürümde düzelmiş hatalar ayıklanır, aynı hatalar birleştirilir. Bir gecede en çok 2 hata ele alınır, bir hata en çok 3 gece denenir.
2. **Düzeltme:** APEX sunucusundaki ücretsiz Google Antigravity ajanı yalnız sadeleşmiş yığın satırlarını ve kodu görür. Raporun serbest yazısı ona gitmez.
3. **Sınırlar (`kapi.py`):** en çok 3 dosya ve 120 satır, yalnız var olan `.kt`; korunan dosyalar ve kalıcı kural satırları değişemez, ağ adresi ve sistem çağrısı eklenemez.
   Sonra derleme, birim denemeleri ve başka bir ücretsiz modelin bağımsız denetimi gelir; denetim cevap vermezse düzeltme geçmez.
4. **Deneme ve yayın:** `iki-uygulama.yml` geçerse main'e yazılır ve `build.yml` yayınlar (açılış kapısı aynen durur). Yayın çıkmazsa kod geri alınır.
   Play hattı yayındaki Play sürümünün etiketinden dallanır, numarayı artırır, `play-aab.yml`'den geçerse kapalı teste yüklenir.
5. **Sonuç:** kısa özet APEX'in Görevler ekranında. Aynı satırdan durdurulur ve yeniden açılır (KV `acik` = `hayir` kapalı demektir, yalnız APEX yazar).

Hata yoksa hiçbir şey değişmez. Hiçbir ücretli hizmet kullanılmaz.

## Gizli değerler
- `PLAY_HIZMET_HESABI` (GitHub gizli değişkeni, sahip ekler): Google hizmet hesabının JSON anahtarı. Yoksa Play kısmı atlanır, kalan her şey çalışır.
- İsteğe bağlı değişken `PLAY_KANAL`: kapalı test kanalının adı; yazılmazsa canlı kapalı test kanalı bulunur.
- APEX sunucusu ve rapor alıcısı GitHub'ın çalışma kimliğini (OIDC) doğrular; ayrıca paylaşılan anahtar yoktur.

## Deneme
- `python3 -m unittest discover -s tools/gece -p 'test_*.py'` ve `node --test tools/gece/*.test.mjs`
- Yayınsız tam gece: iş akışını elle başlat, `deneme` açık. `ornek=tur-bos`, `sahte=true` ve hatalı kodu taşıyan bir `apex/gece-deneme-*` dalıyla hata bulma,
  bozuk ilk cevap, yeniden isteme ve sanal cihaz denemeleri de görülür. Örnekle ya da başka bir kodla çalışan koşu hiçbir zaman yayınlamaz.
- `rapor-alicisi.mjs` Cloudflare Worker `ftv-rapor`'un kodudur (`github-kimlik.mjs` ile birlikte; bağlar: `R` raporlar, `G` durum).
