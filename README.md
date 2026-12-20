# Gen Jarvis + Gen TV OS 27

> **Durum: kaynak kodu oluşturuldu; yayınlanabilir derleme değil.** Bu depo dört Android modülünü, yerel HTTP/WebSocket çekirdeğini, Android TV launcher'ını, Rust/C++ çekirdek kaynaklarını ve kurulum sitesini içerir. Bu çalışma ortamında JDK, Android SDK/NDK, Gradle, Rust/Cargo, ADB ve emülatör yok; bu nedenle APK'lar derlenmedi, açılış ve ağ uçları cihaz/emülatörde test edilmedi, Surge yayını yapılmadı. Site indirme düğmeleri gerçek APK dosyaları yayınlanmadan çalışmaz. Eksik işlevler aşağıda açıkça belirtilmiştir.

## Modüller

| Modül | Uygulama kimliği | Min/Target SDK | Rol |
|---|---|---:|---|
| `app` | `com.genjarvis.app` | 26 / 35 | Telefon: ön plan sunucusu, WebView paneli, Android mikrofon/TTS köprüsü |
| `watch` | `com.genjarvis.watch` | 30 / 35 | Wear OS: telefonla PIN eşleştirme, durum/komut, jiroskop + ivmeölçer ile yerel hareket gönderme |
| `tv` | `com.gen.tvos27` | 26 / 35 | D-pad launcher, uygulama arama/açma, profil uygulama listeleri, ekran koruyucu, Jarvis bağlantı paneli ve GEN IPTV |
| `tablet` | `com.genjarvis.tablet` | 26 / 35 | Eğitmen: telefonla eşleştirme ve yerel öğretme verisi kaydı |
| `shared` | `com.genjarvis.core` | 26 | Yerel HTTP/WebSocket sunucusu, PIN/token, SQLite, komut ve hatırlatıcılar |
| `native/gentv-core` | Rust crate | — | Arama sıralama/tema/odak hesapları, C ABI ve birim testleri |

## Çalışma sözleşmesi

- Telefon uygulaması kullanıcı tarafından açıldığında `connectedDevice` türünde ön plan servisi başlatır. Sunucu `0.0.0.0:8787` üzerinde HTTP ve `/ws` WebSocket sunar; Android `NsdManager` ile `_http._tcp` hizmeti ilan eder. Android uygulamaları `jarvis.local` işletim sistemi ana makine adını rezerve edemez. Sunucu DNS-SD ilanı yapar; mevcut companion uygulamaları otomatik keşfetmez, bu yüzden telefon panelinde görünen IPv4 adresi elle girilmelidir.
- Sunucu yalnızca loopback, site-local ve link-local istemci adreslerine ve loopback/özel ağ Host adlarına izin verir. PIN altı haneli ve 10 dakika geçerlidir; eşleştirme istemci IP'si başına dakikada altı denemeyle sınırlıdır. Başarılı eşleştirmede istemciye 256 bit token döner; telefonda yalnız SHA-256 özeti saklanır. `POST /api/unpair` o tokenı iptal eder.
- **Şifreleme uyarısı:** Bu geliştirme sürümünde yerel taşıma HTTP'dir; token ve içerik ev Wi-Fi'sinde TLS ile şifrelenmez. Port yönlendirmesi açmayın; yalnızca güvenilir yerel ağda deneyin. TLS/sertifika pinning bu kaynakta uygulanmadı.

### HTTP uçları

| Yol | Metot | Yetki | İşlev |
|---|---|---|---|
| `/health` | GET | Yok | Sadece `ok` sağlık yanıtı |
| `/api/local/pairing` | GET | Yalnız loopback | Telefon uygulaması için geçerli PIN ve sona erme zamanı |
| `/api/pair` | POST | PIN | `{"pin":"123456","device":"TV"}` → cihaz tokenı |
| `/api/status` | GET | Bearer | Pil, bağlantı, cihaz modeli, SQLite sayımları ve eşleşmiş cihazlar |
| `/api/command` | POST | Bearer | `{"text":"not al ..."}`; tanımlı çevrimdışı kural komutları |
| `/api/notes` | GET | Bearer | Son 100 not |
| `/api/reminders` | GET | Bearer | Açık hatırlatıcılar |
| `/api/teach` | POST | Bearer | `kind`: `personality`, `rules`, `knowledge`, `voice`; metin telefona kaydedilir |
| `/api/lessons` | GET | Bearer | Kaydedilmiş eğitmen alanları |
| `/api/remote/motion` | POST | Bearer | Saatten doğrulanan sensör örneği; bağlı WebSocket istemcilerine yayın |
| `/api/remote/click` | POST | Bearer | `click`, `double`, `hold`, `back`, `home`, `reset` olayı |
| `/api/remote/state` | GET | Bearer | Son hareket örneği |
| `/api/unpair` | POST | Bearer | Bu cihazın tokenını iptal et |
| `/ws` | WebSocket | Bearer veya `auth.<token>` subprotocol | `status`, `motion`, `click`, `command`, `ping` JSON olayları |
| `/remote/tv.html` | GET | Sayfa açık | Saat hareketini gösteren yerel imleç/kalibrasyon test sayfası |

Tüm komutlar Türkçe kural motoru tarafından yerel işlenir. Şu an `durum`, `not al <metin>`, `notlar`, `not sil <id>`, `hatırlat YYYY-MM-DDTHH:mm <metin>`, `hatırlatıcılar`, `uygulama aç <ad>`, `ara <numara>`, `mesaj <numara> <metin>`, `uyan` desteklenir. Arama/mesaj Android'in onay ekranını açar; SMS gönderimi otomatik yapılmaz. Tanımlanmamış bir istek için model cevabı uydurulmaz.

### Kalıcı veri yolları

- Notlar, hatırlatıcılar ve öğretme alanları: uygulama özel SQLite veritabanı `gen_jarvis.db` (Android uygulama sandbox'ı).
- Telefon pairing PIN/token özeti: `jarvis_pairing_v1` uygulama-özel SharedPreferences.
- Saat ve TV eşleşme tokenları: kendi uygulamalarının uygulama-özel SharedPreferences'ı. Bu modüllerde tokenlar Android uygulama sandbox'ında saklanır.
- Tablet/TV erişiminde her cihaz ayrı PIN ile eşleşir; bu kaynakta dosya, takvim, kişi, çağrı kaydı veya SMS içeriği topluca taranmaz.

## Launcher sözleşmesi

`tv` modülü Android TV HOME/DEFAULT ve `LEANBACK_LAUNCHER` niyetlerini bildirir. Android'in `PackageManager` ile görebildiği `MAIN` + `LAUNCHER` / `LEANBACK_LAUNCHER` uygulamalarını listeler. OK/Enter uygulamayı başlatır; uzun basış favoriye ekler/çıkarır; arama uygulama etiketlerini yerel sıralar; menü kontrol panelini açar. Çocuk ve misafir profillerinde gösterilecek paketler yerel allowlist'ten seçilir.

Jarvis bağlantı kartı telefon URL'si ve PIN ile eşleşir; panel aynı telefondan `/` içeriğini açar. Telefon durumu `/api/status` ile doğrulanır. **Launcher diğer uygulamaların devam eden medya içeriğine/progress'ine erişmez**, gerçek içerik sağlayıcı yokken sahte “İzlemeye devam et” verisi göstermez. Bildirim toplama için kullanıcı Android Bildirim erişimini ayrıca açmalıdır; yalnızca `NotificationListenerService`'e ulaşan bildirimler gösterilir. Güç, ekran ve Wi-Fi ayarları mümkün olduğunda Android sistem ayarlarına yönlendirilir.

Ana ekrandan ekran koruyucu beş dakikalık hareketsizlikte uzay/yıldız çizimi ve saat gösterir. TV'nin gerçek sistem fare enjeksiyonu, Android Remote Service protokolü, tüm kontrol merkezi güç işlemleri ve Android TV cihazı üzerinde navigasyon bu kaynakta tamamlanmış değildir. `/remote/tv.html` yalnızca bu sayfanın içindeki hedefleri fare ile tıklar.

### GEN IPTV

`TvHomeActivity` içindeki GEN IPTV kartı, manifestte dışarıya açılmayan `IptvActivity`'yi başlatır. IPTV taslağı Android TV/D-pad için yerel hazırlanmış ekranlardan oluşur: ana sayfa, canlı kanal/grup listesi ve önizleme, XMLTV rehberi, playlist kaynaklı VOD listesi, kayıtlar, birleşik arama, playlist yönetimi, ayarlar, 2–4 panelli multiview ve oynatıcı OSD.

- Yalnızca kullanıcının girdiği M3U/XMLTV URL'lerinden gelen içerik gösterilir; örnek kanal, program veya VOD verisi gömülü değildir. `docs/iptv-arayuz-arastirma.md` ürün araştırmasını ve özgün ekran/kumanda kararlarını içerir.
- Playlist/EPG URL'leri Android Keystore anahtarıyla AES-GCM şifreli yerel kasada saklanır. Kaynak içeriği cihazda işlenir; URL'ler hiçbir Gen Jarvis bulut hizmetine gönderilmez. HTTP kullanıcısı için şifreli aktarım uyarısı gösterilir. Ağ erişimi için TV manifestinde `INTERNET` izni tanımlıdır.
- Oynatma Android `VideoView`/`MediaPlayer`'a dayanır; codec, HLS, ses izi ve altyazı desteği cihaz/akışa bağlıdır. Kayıt yalnız doğrudan `.ts` akışında, uygulamanın özel depolamasına ve uygulama açıkken denenir. HLS kaydı, arka plan DVR, catch-up URL üretimi, zamanlanmış kayıt ve hatırlatıcı yoktur.
- `IptvTvInputService`/`IptvTvInputBridge`, kullanıcının açık onayıyla kanal ve XMLTV metaverisini Android TV'nin yerel TV Provider'ına sunar; akış URL/başlıkları sağlayıcı kataloğuna yazılmaz, uygulama içi AES-GCM kataloğunda tutulur. Uyumlu sistem Live TV host'u kanalı tune ettiğinde input `MediaPlayer` ile stream'i açar. Senkron elle başlatılır; playlist düzenleme/silme eski dışa aktarımı temizler ve yeni veriyi tekrar göndermek için yeniden onay gerekir.
- TV Input görünürlüğü üretici/host ve sistem izinlerine bağlıdır; sıradan uygulama sistem Google Live Channels APK'sını içermez, değiştirmez veya her TV'de kanal listeleme garantisi vermez. Kaynak incelemesi ve bu kararların sınırları `docs/live-channels-integration.md` dosyasındadır.
- Multiview akış üst sınırı varsayılan olarak 1'dir; artırmak sağlayıcı abonelik limitini veya cihaz decoder kapasitesini doğrulamaz. Ürün/arayüz araştırması uygulama uyumluluğu testi değildir.

## Gerçekleşmeyen / tamamlanmamış gereksinimler

- APK'ya gömülü 1.5B LLM, ONNX/sherpa STT/TTS modeli veya açık uyandırma kelimesi modeli **yok**. Kural motoru çalıştırılabilir kaynak olarak yazıldı; dil modeli cevapları üretemez. Öğretme verisi veritabanına yazılır ancak modele bağlanmaz.
- “Hey Jarvis” uyandırma sözcüğü ve arka plan sürekli dinleme **yok**. Mikrofon düğmesi Android `SpeechRecognizer` ile `EXTRA_PREFER_OFFLINE` ister; bu Android motorunun çevrimdışı dil paketine/cihaza bağlıdır ve uygulama çevrimdışı çalışmasını garanti edemez. TTS sistem Android Türkçe sesini kullanır; özgün gömülü ses modeli yoktur.
- Wear Data Layer / Google Play Services entegrasyonu yoktur. Saat telefonun Wi-Fi IP'sini elle alır; Bluetooth üzerinden adres aktarımı yoktur. Kamera kullanılmaz.
- Eğitmen metni kalıcıdır, fakat model olmadığı için sistem prompt'una uygulanmaz.
- Yerel ağ cihaz taraması, Android TV Remote protokolü, ev otomasyonu, takvim/kişi/dosya izin köprüleri, erişilebilirlik ile dokunma, kablosuz ADB, medya oturumu kontrolü ve tüm cihazlar arası komut eşitleme tamamlanmamıştır.
- Jarvis görünümü WebView/HTML/CSS'dir; panel animasyonları arayüz hareketidir, ancak wake-word/LLM çalışma durumunu temsil etmez. Sunucu/pil/ağ/not sayıları gerçek Android API/veritabanından okunur.
- Çocuk profili uygulama görünürlüğünü launcher içinde filtreler; Android OS düzeyinde uygulama erişimini kilitlemez.
- HTTPS/TLS, imzalı production release, Wear Data Layer, browser speech ve backend stress testleri yoktur.

## Derleme gereksinimleri

- JDK 17, Gradle 8.9+, Android SDK Platform 35, Android Build Tools 35.x, Android NDK, CMake 3.22.1.
- Rust 2021 toolchain ve `aarch64-linux-android` target, yalnız Rust static library'yi JNI'ye bağlamak istendiğinde gerekir.
- `local.properties` içindeki `sdk.dir` Android SDK yolunu göstermeli; Gradle `google()` ve `mavenCentral()` depolarına erişebilmelidir. Bu erişim yalnız geliştirme/derleme içindir; runtime uygulamalar bulut API çağırmaz.

```bash
# Rust çekirdeğinin birim testleri
cargo test --manifest-path native/gentv-core/Cargo.toml

# İsteğe bağlı: Rust staticlib'i Android arm64 için üret, ardından TV JNI derlemesinde kullan
ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/<kurulu-sürüm>" scripts/build-rust-android.sh

# Debug APK'ları oluştur
scripts/build-apks.sh
```

Debug APK yolları derleme başarılı olunca `dist/` altında:

- `dist/gen-jarvis-debug.apk`
- `dist/gen-jarvis-watch-debug.apk`
- `dist/gen-tvos27-debug.apk`
- `dist/gen-jarvis-tablet-debug.apk`

`scripts/build-apks.sh` dört debug APK'yı üretip `dist/` ve site indirme dosyalarına kopyalamak, ardından boyut/SHA-256 listesi yazmak için mevcuttur. Bu çalışma ortamında JDK, Gradle ve Android SDK/NDK bulunmadığından script çalıştırılamadı; `dist/gen-tvos27-debug.apk` ve checksum üretilmedi.

## Kaynak doğrulamaları

`tests/` altındaki Python kontrolleri manifest/modül/API/site kaynaklarının yapısal kontrolleridir; gerçek Android cihaz testi değildir. Android derlemesi, `cargo test`, JVM testi, emulator açılışı ve HTTP/WebSocket uçtan uca testi ancak uygun JDK/SDK/NDK/Rust/emülatör kurulu ortamda çalıştırılabilir.

## GitHub Release ve site

`.github/workflows/android-release.yml` aktif Arena branch'ine push olduğunda JDK/SDK/NDK/Rust kurup dört debug APK üretmeyi, kaynak ve Rust testlerini çalıştırmayı, Android emulator'da telefon HTTP/WebSocket uçlarını ve TV/tablet açılışını; ayrı Wear OS emulator'da saat açılışını denemeyi hedefler. Yalnız bu adımlar geçerse GitHub CLI ile SHA-256 listeli bir GitHub Release oluşturur. Bu release debug-imzalı test APK'larıdır; production imzası değildir. Workflow çalışıp başarılı olmadan release var denemez.

Kurulum sitesi `site/index.html` altındadır. Surge yayını bu turda ayrıca yapılmadı. APK'lar başarılı yerel/GitHub Actions derlemesinden sonra `site/` altına kopyalanır; şu anda statik sitedeki linklerin dosyaları henüz yoktur. Nuvio alan adlarına dokunulmadı.
