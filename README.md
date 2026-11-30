# Media Player

Flutter tabanlı Android yerel müzik ve video oynatıcı projesi.

## Bu sürümde bulunanlar
- Birden fazla yerel ses dosyasını seçip müzik listesine ekleme
- Müzik oynat/duraklat, önceki/sonraki ve ilerleme çubuğu
- Karıştırma ve tekrar kontrolleri
- Birden fazla yerel video dosyasını seçip listeleme
- Video oynatma, zaman çizgisi ve tam ekran görünümü
- Müzik ve video listelerinde arama
- Son seçilen ses/video dosyası yolunu cihazda saklama
- GitHub Actions ile Android APK derleme iş akışı

## APK oluşturma
GitHub deposunda **Actions → Android APK → Run workflow** seçin. İş akışı Flutter Android platform dosyalarını oluşturur, bağımlılıkları kurar, analiz ve release APK derlemesini çalıştırır. Başarılı derleme sonrasında APK, Actions çalışmasının **Artifacts** bölümünde `media-player-release-apk` adıyla bulunur.

## Henüz tamamlanmamış işler
Bu sürüm telefonun bütün medya kütüphanesini otomatik taramaz; kullanıcı Android dosya seçicisiyle dosyaları seçer. Arka plan/kilit ekranı ses servisi, bildirim medya kontrolleri, Android MediaStore otomatik taraması, favoriler, kalıcı çalma listeleri, video altyazıları ve reklam gösterimi henüz tamamlanmamıştır.

## Reklam ve yayın
AdMob reklamları için uygulamaya ait gerçek AdMob uygulama/reklam birimi kimlikleri, gizlilik politikası, gerekli izinler ve Google Play politika uyumu gerekir. Bu depoda henüz gerçek reklam gösterimi etkin değildir; reklam geliri garanti edilemez.

Bu kaynak kodu henüz burada derlenip Android cihazda test edilmiş kabul edilmemelidir. APK derlemesinin başarılı olması GitHub Actions sonucuyla doğrulanacaktır.
