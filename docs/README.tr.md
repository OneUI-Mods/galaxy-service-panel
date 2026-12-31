# Galaxy Service Panel

[日本語](../README.md) · [English](../README.en.md) · [한국어](README.ko.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-TW.md) · [Русский](README.ru.md) · [Português (Brasil)](README.pt-BR.md) · [Bahasa Indonesia](README.id.md) · [**Türkçe**](README.tr.md) · [Español](README.es.md)

Galaxy Service Panel, Samsung Service Mode ekranını daha okunaklı hale getiren bir Vector modülüdür. Service Mode ekranını açmak için Samsung Telefon uygulamasının tuş takımında `*#0011#` tuşlayın.

## Gereksinimler

- Android 15–17 çalıştıran bir Galaxy cihazı (`arm64-v8a`, `minSdk = 35`, `targetSdk = 37`)
- libxposed API 102 destekli Vector

Android 17 çalıştıran Galaxy S26 Ultra üzerinde gerçek cihazda test edilmiştir. Modül yalnızca Service Mode düzeni ve gerekli sınıf/yöntemler eşleştiğinde biçimlendirme uygular; desteklenmeyen ekranlarda varsayılan görünüm korunur.

## Kurulum ve kullanım

1. İmzalı sürüm APK dosyasını [OneUI Mods Manager](https://github.com/OneUI-Mods/OneUIModsManager) veya [Releases](https://github.com/OneUI-Mods/galaxy-service-panel/releases) üzerinden yükleyin.
2. Vector içinde Galaxy Service Panel'i etkinleştirin ve hedef olarak **Service mode RIL** seçin.
3. İlk kurulumdan ve her güncellemeden sonra modülü telefon işlemine yükleyin. Service Mode kapalıyken Vector sıcak yeniden yükleme (hot reload) özelliği de desteklenir.
4. Samsung Telefon uygulamasının tuş takımında `*#0011#` tuşlayın.

Service Mode, telefon işlevleriyle aynı işlemi paylaşır. İşlemi yeniden yüklemeniz gerekirse aramaların veya bağlantının kısa süreli kesilmesinin sorun olmayacağı bir zamanda yapın.

## Service Mode görünümü

- Tanılama değerleri SIM ve bağlantı, LTE (4G) ve NR (5G) gruplarına ayrılır; etiketler ve değerler ekran genişliğine ve yazı boyutuna göre satır kaydırır.
- **Orijinal metin** sekmesi özgün satır numaralarını ve metni gösterir; bir satıra uzun basıp **Kopyala** diyerek o satırı kopyalayabilirsiniz.
- Varsayılan menü eylemleri ve canlı tanılama güncellemeleri çalışmaya devam eder.

### Metin uyumluluğu

Satırların kaybolmaması ve karakterlerin eksilmemesi için bölünmeyen boşluk (NBSP) gibi özel boşluk karakterleri korunur.

## Görünüm ve ayarlar

Galaxy Service Panel ayarları Material 3 açık/koyu temalarını ve desteklenen 10 dilin tamamını destekler. Üst araç çubuğundaki **Dil** menüsünden dili istediğiniz zaman değiştirebilirsiniz.

- **Görünüm** — biçimlendirmeyi açıp kapatabilir, yazı boyutunu (12–20 sp) ayarlayabilir ve desteklenen cihazlarda duvar kağıdına uyumlu dinamik renkleri (Material You) etkinleştirebilirsiniz; kapalıyken veya desteklenmiyorsa standart mavi tema kullanılır.
- **Önizleme** — örnek verilerle düzeni kontrol etmenizi sağlar.
- **Hakkında** — modül durumunu gösterir ve **Açık kaynak lisansları** ekranıyla tam ekranda kütüphane arama ve lisans metni kopyalama sunar.

## Desteklenen diller

Uygulama aşağıdaki 10 dilin tamamını destekler:

- 日本語 / English / 한국어 / 简体中文 / 繁體中文 / Русский / Português (Brasil) / Bahasa Indonesia / Türkçe / Español

Dili araç çubuğu menüsündeki **uygulama içi dil seçici (tüm 10 dil + Sistem dili)** üzerinden veya Android 13 ve üzeri cihazlarda **Ayarlar → Uygulamalar → Uygulama dilleri** altından değiştirebilirsiniz (`android:localeConfig` desteği).

## Açılış sonrası ilk kilit açma

Ayarlara veya önbellekteki keşif sonuçlarına bağlı başlatma işlemleri, cihaz açıldıktan sonraki ilk kilit açma anında çalışır. Android kilit açma olayını dinlediği için periyodik yoklama veya sürekli çalışan bir servis gerekmez; tekrar kilitleme işlemi yinelemez ve ekran kapalıyken güç tasarrufu ile güvenlik davranışları korunur.

## Çökme koruması

Biçimlendirme sırasında hata oluşursa varsayılan görünüme dönülür. `xposed-runtime-kit` tabanlı ortak çökme koruması (`PhoneGuard`), biçimlendirilmiş ekran açıkken **iki dakika içinde üç çökme** algıladığında biçimlendirmeyi otomatik olarak devre dışı bırakır; ilgisiz arka plan ANR'leri, manuel yeniden yüklemeler ve nedeni bilinmeyen çıkışlar sayılmaz.

Modül sürümü, hedef uygulama sürümü veya OS yapı parmak izi (`Build.FINGERPRINT`) değiştiğinde koruma otomatik sıfırlanır. **Hakkında** sekmesindeki **Korumayı temizle ve etkinleştir** seçeneğiyle manuel olarak da devam ettirebilirsiniz.

Ana iş parçacığını engellememek için `PhoneGuard`, disk yazma ve durum kontrollerini özel bir arka plan iş parçacığında yürütür. Ayrıca ART metot satır içi iyileştirmesi (inlining) nedeniyle hook kaçırmalarını önlemek için ortak `InlineDeoptimizer` kullanılır.

## Güncelleme sonrası uyumluluk kontrolü

Hedef uygulamayı güncelledikten sonra Galaxy Service Panel'i bir kez açın, hazırlığın tamamlanmasını bekleyin ve Service Mode'u yeniden açın. Başka bir OneUI Mods uygulaması gerekmez.

DexKit keşif sonuçları uygulamanın özel depolama alanında nesil bazında (modül, hedef uygulama, OS vb.) önbelleğe alınır ve aynı nesilde yeniden tarama yapılmaz. Benzersiz eşleşme bulunamayan özellikler atlanır; tüm OS veya uygulama güncellemeleriyle uyumluluk garanti edilmez.

## Sınırlamalar

Modül yalnızca görünümü değiştirir. Modem ayarları, frekanslar, SIM ayarları ve tanılama yenileme aralıkları değişmez. Tanılama değerleri kaydedilmez veya iletilmez; telefon işlemi ya da cihaz asla otomatik olarak yeniden başlatılmaz.

## Sürüm APK optimizasyonları

Sürüm derlemesi DEX kodunu ve kaynakları küçültmek için R8 kullanır; yalnızca `arm64-v8a` yerel kütüphanelerini ve desteklenen 10 dilin kaynaklarını içerir. Bu sayede APK boyutu ve telefon işlemindeki yerleşik DEX bellek kullanımı azaltılır.

## Geliştirme ve lisanslar

Derleme adımları, mimari ve doğrulama için [geliştirici kılavuzu (Japonca)](development.md) ve [derleme ortamı](build-environment.md) belgelerine bakın. Sorunları cihaz modeli, OS ve hedef uygulama sürümleri ve yeniden oluşturma adımlarıyla birlikte [Issues](https://github.com/OneUI-Mods/galaxy-service-panel/issues) üzerinden bildirin.

Modül lisansı için [LICENSE](../LICENSE), bağımlılık lisansları için uygulama içi veya pakete dahil üçüncü taraf bildirimlerine bakın. Resmi bir Samsung uygulaması değildir.

[OneUI Mods uygulama kataloğu](https://github.com/OneUI-Mods)

## Geliştirmeye destek olun

Bu projeyi yararlı bulduysanız çalışmalarıma [GitHub Sponsors](https://github.com/sponsors/ryuya0124) üzerinden destek olabilirsiniz.

[![Geliştirmeye destek olun](https://img.shields.io/badge/Sponsor-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white)](https://github.com/sponsors/ryuya0124)
