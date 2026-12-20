# Gen TV OS 27 IPTV arayüz araştırması

**Tarih:** 20 Aralık 2026
**Kapsam:** Android TV / Google TV odaklı dokuz oynatıcının yayımlanmış ürün sayfaları, resmî yardım sayfaları, mağaza açıklamaları ve herkese açık ekran görüntülerinin masa başı incelemesi.
**İncelenen ürünler:** TiviMate, OTT Navigator, Sparkle TV, IPTV Smarters Pro, Televizo, iMPlayer, XCIPTV (OTR Player), IBO Player ve Clicker Player.

> **Yöntem ve sınır:** Bu çalışma APK kurup uygulamaları kullanarak yapılmış bir kullanılabilirlik testi değildir. Arayüz akışları, ürünlerin kendi dokümanları ve yayımlanmış ekran görüntülerinin açıklamalarından çıkarılmıştır. Bazı kumanda ayrıntıları yalnızca üçüncü taraf rehber/topluluk kaynaklarında bulunduğu için ayrıca işaretlenmiştir. Ürün sürümü, cihaz, sağlayıcı, abonelik ve EPG verisi değiştikçe menüler ve özellikler değişebilir. Aşağıdaki özellikler rakiplerin beyanıdır; bağımsız doğrulama değildir.

## Kısa sonuç

Bu dokuz uygulamanın ortak iyi örüntüsü, **canlı yayını ana bağlam olarak tutup liste, EPG ve hızlı eylemleri bunun çevresinde açmalarıdır**. En güçlü tamamlayıcı örnekler; TiviMate'in kumanda odaklı TV görünümü ve kişiselleştirilebilirliği, OTT Navigator'ın sağlayıcı/EPG denetimleri, Sparkle'ın PVR kaynak çeşitliliği ve özel kumanda ayarları, Clicker'ın açıkça anlatılmış canlı önizleme + zaman çizelgesi akışı, XCIPTV'nin çoklu ekran kumanda modeli ve Televizo'nun belirgin uzun-basış kısayollarıdır.

Gen TV OS 27 için kopyalanacak bir ürün görünümü değil, şu ilkeler önerilir: **gerçek kaynak verisi dışında içerik göstermemek; TV kumandasında odak ve kısa yolları görünür tutmak; canlı izlerken EPG/listeyi bağlamı kaybetmeden açmak; her ek akışın bağlantı/decoder maliyetini kullanıcıya anlatmak; oynatma ve kaynak kimlik bilgilerini cihazda tutmak.**

## Ürün bazında bulgular

### 1. TiviMate

- **Kaynak / güven düzeyi:** [Resmî ürün sayfası](https://tivimate.com/) ve [Google Play](https://play.google.com/store/apps/details?id=ar.tvplayer.tv&hl=en_US) — özellik ve büyük ekran/uzaktan kumanda iddiaları birincil kaynak. Ayrıntılı tuş eşlemesi için kullanılan [kullanıcı rehberi](https://kr-shop.eureka.com/blogs/news/tivimate-user-guide) ve [TroyPoint rehberi](https://troypoint.com/tivimate/) üçüncü taraf kaynaklardır; sürüme göre değişebilir.
- **Yayımlanmış akış:** İlk kullanımda kullanıcı oynatma listesini ekler; TV/Live görünümünde kanal ve grup listesine, EPG'ye ve oynatıcıya geçilir. Ürün sayfası birden fazla oynatma listesi, favori, arama, catch-up, kayıt, ebeveyn denetimi ve multiview'i listeler. Resmî mağaza açıklaması M3U, Xtream Codes ve Stalker Portal biçimlerini; EPG ızgarasını ve TV kumandası için tasarlanmış arayüzü belirtir. Filmler, diziler ve kayıtlar kaynakta mevcutsa ilgili bölümlerde görünür.
- **Kumanda bildirimi (üçüncü taraf rehberlerden):** OK oynatım sırasında kanal listesini açabilir; yukarı/aşağı kanal değiştirir; sol grup/listeye, sağ program bilgisi/yan panele yönelir; OK'ye uzun basış seçili kanal/program için seçenek açar; sayı tuşları kanal numarasına geçebilir. Tam EPG ile canlı video üstünde kayan liste/panel arasında geçiş anlatılır. Bu, resmî ve sürümden bağımsız bir tuş sözleşmesi olarak kabul edilmemelidir.
- **Güçlü yanı:** Canlı yayını bırakmadan komşu kanalı ve mevcut/sonraki programı inceleme; kapsamlı uzaktan kumanda eşlemesi; playlist, EPG, favori ve görünüm ayarlarının derinliği.
- **Gen TV için ders:** Tam ekran listeye geçişi zorunlu kılmadan canlı görüntü üzerinde hızlı kanal/EPG katmanı sun. Uzun basış menüsünü bağlama göre değiştir ve görülebilir ipucu ver. Tuş eşlemelerini Gen TV'de özgün tasarlamak gerekir; TiviMate'in eşlemesini aynen taklit etmeyin.

### 2. OTT Navigator

- **Kaynak / güven düzeyi:** [Resmî SSS](https://faq.ott-nav.com/), [sağlayıcı özellikleri](https://faq.ott-nav.com/providers/provider-properties), [hata ve otomatik yeniden deneme](https://faq.ott-nav.com/playback/auto-retry), [hızlı eylemler tekeri](https://faq.ott-nav.com/features/quick-wheel) — resmî dokümantasyon.
- **Yayımlanmış akış:** Sağlayıcı ekle (playlist, Xtream, MAC/Stalker vb.) → kanallar/kategoriler ve EPG → canlı oynatım veya medya kütüphanesi. Yardım bölümleri tam TV rehberi, kanaldaki programların eşleştirilmesi, EPG saat kaydırması, kaynak başına codec/network seçenekleri, catch-up/timeshift, kayıtlar, profiller ve medya kütüphanesini belgeliyor. Tam EPG'den program seçme ve kayıt planlama; ayrıca Studio/PiP ile birden fazla akışı izleme akışları mevcut.
- **Kumanda bildirimi:** Oklarla gezinme ve OK ile seçime ek olarak, resmî FAQ herhangi bir ekranda çağrılabilen sekiz eylemli bir **Quick actions wheel** tanımlıyor. Kullanıcı boş bir kumanda tuşuna veya uzun basışa atayabiliyor; oklarla eylem seçip OK ile çalıştırıyor; Back kapatıyor. Oynatıcı hatası için yeniden dene, başka kaynak/kanal seç, listeye dön gibi kararlar belgelenmiş.
- **Güçlü yanı:** Playlist/EPG/network ayarlarının kaynak bazında ayrılması; EPG eşleşme ve saat sorunlarına yönelik teşhis; özelleştirilebilir kısa yol katmanı; başarısız oynatma sonrası açık kurtarma seçenekleri.
- **Gen TV için ders:** Ayarları tek bir küresel duvar yerine kaynak ve oynatıcı bağlamında düzenle. EPG yok/yanlışsa kullanıcıya “veri gelmedi”, “eşleşmedi” ve “saat kayık” durumlarını ayırt ettir. Hızlı eylem çarkını özgün, sade bir Gen menüsü olarak değerlendirin; her aksiyonun gerçekten desteklenip desteklenmediğini gösterin.

### 3. Sparkle TV

- **Kaynak / güven düzeyi:** [Resmî ürün sayfası ve ekran görüntüleri](https://www.sparkleplayer.com/) — birincil kaynak.
- **Yayımlanmış akış:** Kanal listesi/kanal rehberi ile tam program rehberi; EPG'de kanal logoları ve program görselleri; oynatıcı üst katmanı ve multiview ekranı resmî sayfada gösteriliyor. Desteklenen girdiler M3U/M3U8, Xtream Codes ve XMLTV yanında HDHomeRun, Plex, Jellyfin, Tvheadend gibi kaynakları da kapsıyor. Arama kanalları, programları, filmleri ve dizileri kapsayabiliyor. Ürün sayfasında timeshift, DVR, VOD, çoklu kaynak, favori ve multiview bazı plan/Plus özellikleri olarak işaretlenmiş.
- **Kumanda bildirimi:** Sayfa Android TV/Google TV/Fire TV hedefini ve özelleştirilebilir uzaktan kumandayı belirtiyor; ekran görüntüleri rehber ve oynatıcı bağlamını gösteriyor. Tuşların tam varsayılan haritası bu incelemede resmî dokümanda doğrulanmadı.
- **Güçlü yanı:** Geleneksel IPTV dışı tuner/ev medya kaynaklarını aynı TV rehberine taşıma; AFR, çoklu ses/altyazı, tema ve PVR bütünlüğü.
- **Gen TV için ders:** Soyut veri modeli canlı kanal + program + kaynak ilişkisini ayırmalı; böylece EPG/kanal ekranı gerçek kaynağın verdiği logo ve görselleri gösterebilir. Ancak kullanıcı istemediği kaynak türlerini ve ücretli/hesaplı katmanları varsayılan kapsam saymayın.

### 4. IPTV Smarters Pro (WHMCS Smarters)

- **Kaynak / güven düzeyi:** [WHMCS Smarters ürün sayfası ve ekran görüntüleri](https://www.whmcssmarters.com/android-app-for-xtream-codes-iptv-smarters/) — özellik ve ürün ekranları için birincil kaynak. [Smarters Player sayfası](https://smartersplayer.tv/en) farklı güncel/çok platformlu ürün dağıtımına örnektir; ürün ve mağaza adları/sürümleri karıştırılmamalıdır.
- **Yayımlanmış akış:** Girişte kullanıcının kendi sunucu/hesap veya M3U dosyası/URL'si; ardından ana panelden Live, Movies, Series ve Radio alanları; canlı içerikte kanal listesi ve EPG; oynatıcı ayarları ve kaynak destekliyorsa kayıt/catch-up. Resmî ürün sayfasında login, dashboard, EPG, live ve settings ekran görüntüleri ile M3U URL/file, EPG, recording/catch-up, parental control, multiscreen ve external player özellikleri bulunuyor.
- **Kumanda bildirimi:** Android TV desteği belirtiliyor; ancak bu masa başı incelemede WHMCS birincil kaynağından tüm D-pad tuşları ve uzun basış davranışı doğrulanamadı. Bu nedenle belirli tuş eşlemeleri varsayılmamalıdır.
- **Güçlü yanı:** Canlı yayın, film, dizi ve radyoyu belirgin ayrı bilgi mimarisiyle sunması; farklı kaynak ekleme yolları ve medya türlerine göre düzen.
- **Dikkat:** “IPTV Smarters” adıyla benzer/üçüncü taraf uygulamalar var. Bu rapor yalnız WHMCS Smarters'ın resmî ürün tanımını baz alır; mağaza bulunabilirliği ve özellikler platform/sürüme göre değişebilir.
- **Gen TV için ders:** Ana menü kategorilerini kaynak verisiyle koşullu gösterin. Kullanıcıda VOD yoksa boş, yanıltıcı kartlar yerine kaynak ekleme/eksik alan açıklaması gösterin.

### 5. Televizo

- **Kaynak / güven düzeyi:** [Google Play uygulama sayfası](https://play.google.com/store/apps/details?id=com.ottplay.ottplay&hl=en_US) ve [geliştirici sayfası](https://televizo.net/) — özellikler ve ekran görüntüleri için birincil. [Kumanda rehberi](https://hometeq.ca/televizo/) ve [XDA geliştirici/topluluk konusu](https://xdaforums.com/t/app-5-0-televizo-iptv-player.3956790/) ikincil/topluluk kaynağıdır; güncel sürümde yeniden doğrulanmış sayılmaz.
- **Yayımlanmış akış:** Playlist yarat/ekle → kategori ve kanal listesi → tam ekran kanal → program rehberi/arsiv (playlist destekliyorsa). Ürün açıklaması birden fazla playlist, EPG, catch-up, arama/sıralama, favoriler, ebeveyn denetimi, ses ve altyazı seçimini listeler; uygulama içerik sağlamaz.
- **Kumanda bildirimi (ikincil rehber/topluluk):** OK kontrol çubuğunu açar; tam ekranda OK'ye uzun basış EPG'yi, aşağı kanal listesini, yukarı kanal/program ayrıntısını açabilir; sol/sağ kanal değiştirir; Back geri gider. Renkli tuşlar da ek işlemlere atanabildiği raporlanmış. Bu harita resmî API sözleşmesi değildir.
- **Güçlü yanı:** Uzun basışla rehber/arsive ulaşım ve kanal listesiyle tam ekran oynatım arasında az adım; birden fazla playlist/EPG kaynağını düzenleme.
- **Gen TV için ders:** Kumanda davranışını ilk kurulumdan sonra görünür “OK: aç · uzun bas: işlemler · Back: geri” ipuçlarıyla öğretin. Kısayolları sabit ve tutarlı tutun; EPG/catch-up işareti yalnızca kaynak gerçekten sunuyorsa gösterilsin.

### 6. iMPlayer

- **Kaynak / güven düzeyi:** [Resmî ürün sayfası](https://implayer.tv/), [resmî dokümantasyon](https://help.implayer.tv/), [Premium karşılaştırması](https://help.implayer.tv/1.+Getting+Started/1.4+Premium+Subscription) — birincil.
- **Yayımlanmış akış:** Resmî sayfa Live TV, VOD, tam EPG, kayıt/indirme ve özelleştirmeyi anlatıyor. Apple TV örnek ekranları ana menü, EPG ve film görünümü başlıklarıyla yayımlanmış. Dokümantasyonda Playlist & VOD, device panel, favoriler, özel canlı grup oluşturma ve Sync/Cloud Management ayrı alanlar. Android TV'nin ayrıntılı D-pad tuş haritası bu araştırmada bulunmadı.
- **Kumanda bildirimi:** Kamuya açık kaynaklarda tam tuş eşlemesi doğrulanamadı; iddia edilmiyor.
- **Güçlü yanı:** Canlı TV/VOD/rehberin yanında kanal gruplarını birleştirme ve cihaz/ayar yönetimine sistematik destek.
- **Dikkat:** Bulut Sync/Device Management özellikleri mevcut; Gen TV OS istenen tasarım kararında playlist ve kimlik bilgilerini buluta senkronize etmeyin. Burada iMPlayer'ın cloud özellikleri rakip olarak belgelenmiş, benimsenmesi önerilmiyor.
- **Gen TV için ders:** Kanal grubu/favori düzenlemesini playlist kaynağından ayrı, kullanıcının yerel görünümü olarak ele alın; bulut hesabı zorunlu kılmayın.

### 7. XCIPTV / OTR Player

- **Kaynak / güven düzeyi:** [XCIPTV Android sayfası](https://www.ottrun.com/app_android.php), [OTR Player dokümantasyonu](https://wiki.ottrun.com/homepage/xciptv), [Multi-Screen rehberi](https://wiki.ottrun.com/homepage/xciptv/features/multi-screen) — yayıncı dokümantasyonu. OTR sayfası ürünü “formerly XCIPTV Player” olarak tanımlıyor; adlandırma sürüme göre farklılaşabilir.
- **Yayımlanmış akış:** Portal/playlist sağlayıcısı ile giriş → Live TV/EPG, VOD, series ve catch-up alanları → oynatım ve ayarlar. Yardım sayfası ExoPlayer ve VLC yerleşik oynatıcıları, adaptif HLS, favoriler, ebeveyn denetimi, kayıt ve program hatırlatmalarını listeliyor. Multi-screen rehberinde ekran başına `+` kanal seçici açılıyor; D-pad/touch ile görünüm kontrolleri çağrılıyor. Dört eşzamanlı akış için sağlayıcının connection limiti ve cihazın birden fazla hardware decoder kapasitesi gerekiyor.
- **Kumanda bildirimi:** Android TV kumandası için D-pad gezinme belirtilmiş. Ek telefon kumandası OTR Remote ile aynı yerel ağdaki uygulamaya pairing code/IP ve port üzerinden bağlanır; bu, Android TV standart kumandasının haritası ile aynı şey değildir.
- **Güçlü yanı:** Her çoklu ekran penceresine ayrı kanal seçimi; akış sayısı ve cihaz decoder kısıtını açıkça belirtme; birden fazla player engine seçeneği.
- **Gen TV için ders:** Multiview'e girmeden önce bağlantı adedi ve cihaz kapasitesini açıkça bildir. Oynatıcı hatalarında tanımsız başarı vaadi yerine deneme/başka kanal/geri dönüş seçenekleri sun.

### 8. IBO Player

- **Kaynak / güven düzeyi:** [IBO Player ana sayfası](https://iboplayer.com/) ve [resmî destek](https://iboplayer.com/support) — birincil. İlgili sayfa pazarlama ifadeleri içerdiğinden özellikler bağımsız olarak doğrulanmamıştır.
- **Yayımlanmış akış:** Resmî destek sayfasındaki kurulum: uygulamayı kur → ilk açılışta deneme ve cihaz MAC ID/Device Key → IBO web panelinde Manage Playlist ile M3U/M3U8 URL ekle → TV uygulamasını yeniden başlat. Sayfa 7 günlük deneme ve sonrasında lisans akışını da anlatıyor. Bu kaynakta Live/EPG/VOD ekranlarının adım adım UX'i ve Android TV D-pad haritası yeterince açıklanmıyor.
- **Kumanda bildirimi:** Bu masa başı araştırmada resmî tuş eşlemesi veya tam ekran akışı bulunmadı; tahmin edilmiyor.
- **Güçlü yanı:** İlk kurulumun kısa, cihaz kodu ile ilişkilendirilmiş olması.
- **Gen TV için ders / ayrışma:** IBO'nun web paneli üzerinden playlist ekleme deseni, kullanıcının yerel veri tercihiyle uyuşmuyor. Gen TV akışında playlist URL/kimlik bilgileri yerel Android uygulamasında saklanmalı; harici web paneli, MAC/Device Key hesabı veya lisans adımı olmamalı.

### 9. Clicker Player

- **Kaynak / güven düzeyi:** [Resmî Clicker IPTV Player sitesi](https://clickerplayer.com/) — sayfada açıklanan ekranlar ürünün gerçek ekran görüntüsü olarak etiketlenmiş; bu ifade yayıncının beyanıdır, tarafımızca APK üzerinde doğrulanmadı.
- **Yayımlanmış akış:** Ana sayfa “şimdi ne var” spotlight'ı ve Live Now rafı; Live ekranında kanal grupları, şimdi/sonraki program, canlı önizleme ve Watch live; TV Guide'da 7 günlük yatay zaman çizelgesi ve “şimdi” çizgisi; oynatıcıda LIVE işaretli bilgi şeridi ve kontrol ipuçları; Search'te kanal, VOD ve Guide filtreleri; Movies/Series'de poster/season; Multi-view'da dört kanala kadar görünüm. M3U, Xtream ve Stalker kaynakları destekleniyor. Ürün sayfası EPG/reminder/catch-up gibi kaynak koşullu yetenekleri, Android TV D-pad ve numara tuşu aramasını anlatıyor.
- **Kumanda bildirimi:** Live ekranında kanal gezinme ve OK ile izle; multiview'da D-pad vurgulu pencereyi/sesi değiştirir, OK seçili akışı tam ekrana alır; sayı tuşları kanal ayarı yapar. Bu açıklamalar resmî siteye aittir; bağımsız test edilmedi.
- **Güçlü yanı:** Baştan sona net anlatılan Home → Live preview → Guide → Player → Search/VOD/Multi-view akışı; odaklanan multiview penceresinde sesin takip etmesi; gerçek kaynak verisini öne çıkarma.
- **Dikkat:** Sitede opsiyonel Cloud Sync ve sunucularından geçen telefon kumandası da anlatılıyor. Gen TV'nin yerel-gizlilik kuralında bunlar varsayılan olarak kullanılmamalı.
- **Gen TV için ders:** Ekran akışı açık ve öğrenmesi kolay; bunu Gen TV'nin kendi görsel diliyle kurun. “Önizleme” yalnızca gerçek seçili kanalın yayını veya gerçek EPG/kanal metaverisi varsa gösterilmeli.

## Kısa karşılaştırma

| Oynatıcı | Öne çıkan TV akışı | Kumanda hakkında yayımlanmış bulgu | Öne çıkan özellikler | Gen TV açısından dikkat |
|---|---|---|---|---|
| TiviMate | Canlı üstü kanal/rehber panelleri + tam EPG | Resmî TV kumandası hedefi; ayrıntılı eşleme üçüncü taraf rehberlerde | Favoriler, arama, çoklu liste, EPG, catch-up, kayıt, multiview | Tuş haritası sürüm ayarı olabilir; aynen kopyalanmamalı |
| OTT Navigator | Provider → Live/EPG → Library/Studio | Özelleştirilebilir 8 eylemli teker resmî belgeli | Kaynak bazlı EPG/network/codec, profiles, kayıt, Studio/PiP | Çok ayar kolayca karmaşıklaşabilir |
| Sparkle TV | Kanal listesi/EPG, oynatıcı, multiview | Kumanda özelleştirme beyanı; tam harita doğrulanmadı | OTA/ev sunucusu dahil çeşitli kaynaklar, DVR/PVR | Plus ve kaynak bağımlılıklarını açık belirtmeli |
| IPTV Smarters Pro | Live, Movies, Series, Radio ana kategorileri | Resmî ayrıntılı D-pad haritası bulunamadı | Xtream/M3U, EPG, multi-screen, kayıt/catch-up beyanı | İsim/ürün klonları; kaynak yoksa kategori gizlenmeli |
| Televizo | Playlist/kategori → kanal → tam ekran/EPG | Uzun OK, aşağı liste, sol/sağ zap gibi ikincil rehber bildirimi | Çoklu liste/EPG, arama, favori, ses/altyazı | Harita üçüncü taraf; resmi sürümde tekrar test gerektirir |
| iMPlayer | Live TV, VOD, EPG ve yönetim | Kesin Android TV tuş haritası doğrulanmadı | Gruplar, kayıt/indirme, sync/cloud | Bulut seçenekleri yerel veri tercihiyle çelişebilir |
| XCIPTV / OTR | Live/EPG, VOD/Series, Multi-screen | D-pad, telefon kumandası ayrı dokümante edilmiş | 4-screen, kayıt/hatırlatma, player seçenekleri | Bağlantı limiti ve decoder sayısı kritik |
| IBO Player | Web playlist kurulumu → TV uygulamasını yeniden başlatma | Doğrulanmış D-pad haritası bulunamadı | M3U/M3U8 ve web playlist yönetimi | MAC/Device Key + web paneli yerel-gizlilik tercihi değil |
| Clicker Player | Spotlight → Live preview → 7 günlük grid → player | Resmî açıklamada kanal/numara ve multiview odağı | Birleşik arama, gerçek preview, 4-screen, source-conditional EPG | Cloud Sync/phone remote opsiyonel; Gen TV yerel kalmalı |

### Özellik kapsamı notu

- **M3U/playlist:** İncelenen ürünlerin çoğunda temel giriş yöntemi. Xtream, Stalker, tuner/ev sunucusu desteği ürün ve sürüme göre farklı.
- **EPG:** Genellikle sağlayıcı veya ayrı XMLTV verisine bağlıdır. Kanal ID/adı eşleşmiyorsa program rehberi boş veya yanlış olabilir; arayüz sahte program başlıkları üretmemeli.
- **Catch-up, timeshift, recording:** Hem playlist/sağlayıcı hem cihaz/decoder/depoma koşullarına bağlıdır. “Uygulamada düğme var” olması kaydın veya arşivin çalışacağını garanti etmez.
- **Multiview:** Gerçekten aynı anda birden fazla stream açar. Sağlayıcının izin verdiği bağlantı sayısı, decode yeteneği, ağ ve güç tüketimi kullanıcıya anlatılmalıdır.
- **VOD:** M3U içindeki her başlık otomatik olarak film/dizi metaverisi taşımaz. Başlık/poster/sezon özeti yalnızca kaynak sağlamışsa kullanılmalı.

## Beş güçlü fikir

1. **Canlı bağlamı koruyan kanal/EPG katmanı — TiviMate, Clicker:** Kullanıcı listeye bakarken aktif yayını tamamen kapatmak zorunda kalmasın. Back/OK ile canlı yayına dönüş açık ve tahmin edilebilir olsun.
2. **Zaman çizgili, “şimdi” göstergeli gerçek EPG — TiviMate, OTT Navigator, Clicker:** Kanal satırları, zaman ölçeği, seçili program bilgisi, EPG veri aralığı ve “şimdi” çizgisi. Geçmiş/gelecek programı yalnızca kaynak verisi kapsıyorsa çiz.
3. **Seçili kanalda kontrollü önizleme + şimdi/sonraki — Clicker, Sparkle:** Odak bir kanalda kısa süre kalınca önizleme başlatılabilir; kanal değiştirirken önceki preview kapatılmalı, cihaz/sağlayıcı bağlantı sınırı gözetilmeli ve ayarlardan kapatılabilmeli.
4. **Bağlama duyarlı uzun basış ve hızlı eylem — TiviMate, OTT Navigator, Televizo:** Kanalda favori/oynat, programda hatırlat/kaynak destekliyorsa kayıt/catch-up, oynatıcıda ses/altyazı/kanal listesi. Tuş ipuçları görünür ve özelleştirilebilir olmalı.
5. **Odak/ses seçimi belli olan multiview — Clicker, XCIPTV, Sparkle:** Her pencereye playlist'teki gerçek kanal seçilir; D-pad seçili pencereyi gösterir; sesin hangi ekrandan geldiği açıkça belli olur; OK ile tam ekran. Kaynak bağlantı limiti ve cihazın eşzamanlı decode kapasitesi ön kontrolü yapılır.

## Gen TV OS 27 için özgün tasarım kararları

Bunlar rakiplerin ekranlarını kopyalama talimatı değil; Gen TV için bu araştırmadan çıkarılan bağımsız karar taslağıdır.

### Görsel sistem

- Jarvis / tvOS hissi için siyah-antrasit zemin, ölçülü altın vurgu ve özgün çizgisel HUD dili; rakip logoları, ekran görselleri, ikonları veya marka öğeleri kullanılmamalı.
- D-pad odağı, TV mesafesinden okunur metin boyutu ve güvenli overscan kenar boşluğu her ekranda tutarlı olmalı. Seçili öğe yalnız renkle değil, belirgin kenar/ölçek/etiketle de ayırt edilsin.
- Hareket, yükleme ve “canlı” durumu ürünün gerçek durumunu temsil etsin. Animasyon “AI çalışıyor”, “kanal açık” veya “EPG yüklü” izlenimi vermesin.

### Bilgi mimarisi ve davranış

- IPTV Home: gerçek favoriler, son açılanlar ve kaynak EPG'sinin “şimdi” verisi varsa yüzeyde göster. İlk kurulum/boş kaynakta sahte kanal/film kullanmak yerine **Playlist ekle** ve kaynak/EPG kurulum adımlarına götür.
- Live: kaynak grupları, numara/ad, favori işareti ve gerçek “şimdi/sonraki” program. Uzun basış menüsü favori/gizle/kaynak bilgisi gibi yerel ve desteklenen eylemlerle sınırlı olsun.
- Preview: yalnız gerçek kanal URL'si veya kaynağın sağladığı logo/metadata ile. Birden fazla önizleme oturumunu varsayılan açma; bağlantı sayısı belirsizse tek preview, süre/kapama ayarı ve net durum mesajı kullan.
- Player OSD: kanal/ad, canlı/EPG bilgisinin gerçekten var oluşu, oynatıcı durumu, ses/altyazı ve desteklenen kontroller. Hata mesajında HTTP hata sınıfı ve “sağlayıcı/ağ/uygulama ayarını kontrol et” ayrımı yapılabilir; başka kanal/decoder gibi seçenekler yalnız gerçekten uygulandıysa gösterilmeli.
- EPG: EPG kaynak saati ve kanal eşleşmesi yerel ayarları; boş rehberde “veri yok/kanal eşleşmedi/indirme tamamlanmadı” gibi ayırt edici boş durum. Program kaydı veya reminder yalnız bu işlev teknik olarak tamamlanınca etkinleştirilsin.
- VOD ve Series: yalnız playlist/API'de mevcut kayıtlar; poster, açıklama, sezon veya devam etme noktası yalnız kaynak/yerel gerçek durumla. Playlist kategori adı üzerinden VOD olduğu sonucuna varılırsa kullanıcının kategori eşlemesini düzeltmesine izin ver.
- Recordings: yalnız uygulamanın gerçekten oluşturduğu ve dosya yolu doğrulanmış kayıtlar. Desteklenmeyen protokol veya depolama izninde kaydı “başarılı” gösterme.
- Unified Search: mevcut playlist/EPG/VOD meta verisinde yerel arama; Türkçe `I/İ/ı/i` eşdeğerli ve büyük/küçük harf duyarsız normalizasyon; sonuç türü ve kaynak grubu belli olsun. Uzak arama servisi, analitik veya içerik indeksi gerekmesin.
- Playlist management: URL/file ve EPG kaynağını kullanıcı cihazında tut; parola/URL'yi log, crash raporu, paylaşım URL'si, bildirim veya bulut yedeğine koyma. Secret alanlarını varsayılan maskeli yap, silme/yenileme onayı ver. URL indirmede TLS'yi tercih et; bağlantı zaman aşımı, boyut limiti, yönlendirme/host denetimi, XML entity/DTD kapatma ve hata temizleme uygula.
- Settings: oynatıcı, görünüm, EPG, kaynak/playlist ve gizlilik ayarlarını birbirinden ayır. Kullanıcının oynatma listesi/sağlayıcı bağlantı sayısı ve yerel güvenlik tercihleri için açık göstergeler olsun.
- Multiview: yalnızca gerçek kaynak seçimiyle 2/3/4 panel. Varsayılan kapalı; akış sayısı başlamadan uyarı; ses seçili paneli takip etsin; kaynak limiti/cihaz decoder desteği yetmiyorsa engelle veya daha düşük sayı öner. Demo/test kanalı ekleme.

### Android TV Live Channels ile sistem entegrasyonu

Google Play'deki Live Channels ikilisi, IPTV player listesindeki dokuz uygulamayla aynı tür ürün değildir; Android TV'de sistem TV girişlerini/kanallarını tüketen host rolündedir. Daha sonraki entegrasyon incelemesinde APK yerine [LineageOS Android TV Live TV açık kaynak aynasının](https://github.com/LineageOS/android_packages_apps_TV) `lineage-24.0` dalındaki Android TV Input Framework/TV Provider akışı okundu. Bu AOSP sistem uygulaması Google Play APK'sının kaynak kodu veya sürüm eşdeğeri sayılmamalıdır; bu incelemede ikili indirilmedi veya decompile edilmedi.

Gen IPTV için uygun sınır: kendi `TvInputService`'ini kaydetmek ve kullanıcı onayıyla yerel kanal/EPG metaverisini TV Provider'a vermek; sağlayıcı URL/parolalarını sistem TV kataloğuna taşımamak. Normal uygulamanın sistem kanal görünürlüğü ve host playback'i OEM/sistem izinleriyle sınırlı olabileceği için cihaz testi gerekir. Teknik karar/eksikler `docs/live-channels-integration.md` dosyasındadır.

### Proje ve altyapı doğrulaması

Çalışma alanında `tv` adlı Android TV launcher modülü bulundu: uygulama kimliği `com.gen.tvos27`, ana ekran kaynağı `tv/src/main/java/com/gen/tvos27/TvHomeActivity.kt`. Ancak bu incelemede IPTV oynatıcısı veya ilgili mevcut altyapı doğrulanmadı: TV modülünün bağımlılığı yalnızca `:shared`; `Media3`, `Room` ve M3U/EPG işleyen Rust kodu için kaynak bulunmadı. `native/gentv-core` IPTV parser/oynatıcı altyapısı olarak kabul edilmemeli. Bu nedenle, sonraki uygulama aşamasında gerçek repository kaynakları ve bağımlılıkları ayrıca incelenmeli; çalışmayan bir altyapı varmış gibi iddia edilmemeli.

## Kaynakça

**Birincil kaynaklar ve ürün belgeleri**

- TiviMate: [tivimate.com](https://tivimate.com/), [Google Play](https://play.google.com/store/apps/details?id=ar.tvplayer.tv&hl=en_US)
- OTT Navigator: [FAQ ana sayfa](https://faq.ott-nav.com/), [provider properties](https://faq.ott-nav.com/providers/provider-properties), [auto retry](https://faq.ott-nav.com/playback/auto-retry), [quick actions wheel](https://faq.ott-nav.com/features/quick-wheel)
- Sparkle TV: [sparkleplayer.com](https://www.sparkleplayer.com/)
- IPTV Smarters / WHMCS Smarters: [resmî Android ürün sayfası](https://www.whmcssmarters.com/android-app-for-xtream-codes-iptv-smarters/), [Smarters Player](https://smartersplayer.tv/en)
- Televizo: [Google Play](https://play.google.com/store/apps/details?id=com.ottplay.ottplay&hl=en_US), [televizo.net](https://televizo.net/)
- iMPlayer: [implayer.tv](https://implayer.tv/), [help.implayer.tv](https://help.implayer.tv/), [Premium dokümantasyonu](https://help.implayer.tv/1.+Getting+Started/1.4+Premium+Subscription)
- XCIPTV / OTR: [Android sayfası](https://www.ottrun.com/app_android.php), [OTR Player dokümantasyonu](https://wiki.ottrun.com/homepage/xciptv), [multi-screen](https://wiki.ottrun.com/homepage/xciptv/features/multi-screen), [remote control](https://wiki.ottrun.com/homepage/xciptv/remote-control)
- IBO Player: [iboplayer.com](https://iboplayer.com/), [support](https://iboplayer.com/support)
- Clicker Player: [clickerplayer.com](https://clickerplayer.com/)

**İkincil kumanda/UI kaynakları**

- TiviMate: [KR Technology remote/menu guide](https://kr-shop.eureka.com/blogs/news/tivimate-user-guide), [TroyPoint guide](https://troypoint.com/tivimate/)
- Televizo: [HOMETEQ review/remote guide](https://hometeq.ca/televizo/), [XDA community thread](https://xdaforums.com/t/app-5-0-televizo-iptv-player.3956790/)

**İnceleme kaydı:** Sayfalar 20 Aralık 2026 tarihinde çevrimiçi okunmuştur. Herhangi bir uygulama APK'sı indirilmemiş, yüklenmemiş veya çalıştırılmamıştır. İçerik ve ekran verileri test listeleriyle doğrulanmamıştır.
