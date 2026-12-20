# Android TV Live Channels uyumluluk incelemesi

**Tarih:** 20 Aralık 2026
**Amaç:** Gen IPTV playlist/EPG verisini Android TV'nin standart TV Input Framework'ü üzerinden, uyumlu bir sistem TV rehberine sunmak.

## Kaynak ve kapsam sınırı

Depodaki IPTV araştırma belgesinde TiviMate ve Televizo için Google Play sayfaları var; bu çalışma ağacında Google Live Channels'a ait APK, doğrudan indirme bağlantısı veya Play paket bağlantısı bulunamadı. Bu ortamın dış ağ izin listesi Google Play/Google dağıtım hostlarını kapsamıyor. Ayrıca bu oturumda `jadx`, `apktool`, `aapt` veya bir Google Live Channels APK'sı bulunmuyor. Dolayısıyla Google'ın dağıtılan APK'sı indirilmedi, decompile edilmedi veya içindeki kod/asset'ler kopyalanmadı.

Bunun yerine herkese açık [LineageOS Android TV Live TV kaynak aynası](https://github.com/LineageOS/android_packages_apps_TV) içindeki `lineage-24.0` dalı, `516b33d` commit'i incelendi. Kaynak README'si Live TV'yi Android TV için açık kaynak referans ve sistem uygulaması olarak tanımlıyor; incelenen AOSP dosyalarında Apache 2.0 başlıkları var. Bu, Play Store'daki belirli Google Live Channels ikilisiyle aynı ürün/sürüm olduğu iddiası değildir. Kaynak yalnızca mimari ve Android API akışını anlamak için kullanıldı; AOSP dosyaları projeye kopyalanmadı.

## Teknik bulgu ve uygulanan yaklaşım

System Live TV uygulaması, tuner/provider kanallarını Android TV Input Framework ve TV Provider kataloğundan tüketir. Bu nedenle Gen IPTV'ye Google'ın sistem uygulamasını paketlemek veya onun iç kodunu kopyalamak yerine standart `TvInputService` uyumluluk katmanı eklendi:

- `IptvTvInputService` kendi input oturumunu oluşturur; host bir kanal URI'sine tune ettiğinde Android `MediaPlayer` ile seçilen gerçek M3U akışını açar.
- `IptvTvInputBridge`, kullanıcı IPTV Ayarları'nda açıkça onay verince kanal adı/grubu ve mevcut XMLTV programlarını yerel Android TV `TvProvider` kataloğuna aktarır.
- Stream URL'leri, referer ve user-agent başlıkları TV Provider'a yazılmaz. Opaque kanal kimliğiyle eşleştirilen yayın kataloğu Android Keystore AES-GCM anahtarıyla uygulamanın özel dosyasında şifreli saklanır.
- Manifest `BIND_TV_INPUT` korumalı hizmeti ve TV Input metadata XML'ini bildirir. Uygulamanın kendi canlı/EPG ekranları, Live TV host bulunmasa da kullanılabilir.

## Kesin sınırlar

Bu entegrasyon Google Live Channels APK'sını getirmez veya onun yerini almaz. Kullanıcının TV'sinde Live Channels/AOSP Live TV ya da başka bir TV Input host kurulu olmalı; Android sürümü, input ayarları, kanal görünürlüğü ve üretici politikaları uyumlu olmalıdır. Android TV sistem TV kataloğu sütunlarının bazıları normal uygulamalara kapalıdır; Gen TV OS sistem/privileged uygulama olarak imzalanmadığından her cihazda host içindeki kanal görünürlüğü garanti edilemez. Yalnız gerçek Android TV cihazı/emülatöründe input'un etkinleştirilmesi, TvProvider yazma izinleri, rehber görünürlüğü ve gerçek stream playback doğrulayabilir.

Kullanıcı exact Google APK'sını ayrıca incelenmesini istiyorsa yasal olarak edinilmiş APK dosyasını veya izin verilen bir host üzerindeki doğrudan dosya yolunu sağlamalıdır. İkili incelense bile telifli kod veya asset'ler Gen TV'ye kopyalanmamalı; yalnızca bağımsız ve uyumlu davranışlar uygulanmalıdır.
