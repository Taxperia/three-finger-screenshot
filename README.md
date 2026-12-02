# 3 Parmak SS

Samsung Galaxy S25 Ultra (ve Android 11+ telefonlar) için, Oppo/Realme telefonlardaki
**"3 parmakla basılı tutup alan seçerek ekran görüntüsü alma"** özelliği.

1. Üç parmağını ekrana **yan yana** koy ve ~0,8 sn **basılı tut**.
2. Telefon titreşir, ekran görüntüsü alınır, kırpma ekranı açılır.
3. Alanı sürükleyerek seç: **Kaydet** (Galeri > DCIM/Screenshots), **Paylaş** veya **Kopyala**.

## Oyunlarda yanlışlıkla çalışmaz

Hareket yalnızca şu koşulların hepsi sağlanırsa tetiklenir:

- Tam 3 parmak (4. parmak gelirse iptal)
- Üç parmak da 0,25 sn içinde ekrana değmiş olmalı
- Parmaklar ekranın o anki yatay ekseninde **yan yana** ve aynı hizada olmalı
  (komşu parmak aralığı 7–32 mm, aralıklar birbirine yakın, dikey sapma ≤ 24 mm)
- Parmaklar basılı tutma süresince 6 mm'den fazla kaymamalı

Ek olarak: **Oyunlarda hiç çalışmasın** seçeneği ve **hariç tutulan uygulamalar** listesi var.

## Neden Shizuku?

Android, normal uygulamaların ekrandaki dokunuşları arka planda dinlemesine izin vermiyor.
Erişilebilirlik servisi dokunuşları ancak *yutarak* okuyabiliyor; bu da oyunları ve kaydırmayı bozar.
Bu uygulama [Shizuku](https://shizuku.rikka.app/) ile ADB (shell) yetkisi alır ve dokunmatik ekranı
`/dev/input` üzerinden **yalnızca okur**: hiçbir dokunuşu engellemez ya da değiştirmez.
Ekran görüntüsü de aynı yetkiyle `screencap` ile alınır.

## Kurulum

1. [Releases](../../releases/latest) sayfasından `UcParmakSS.apk` dosyasını telefona indirip kur
   (bilinmeyen kaynaklardan yüklemeye izin vermen istenebilir).
2. Play Store'dan **Shizuku**'yu yükle.
3. Ayarlar > Telefon hakkında > Yazılım bilgileri > **Yapım numarası**'na 7 kez dokun (Geliştirici seçenekleri açılır).
4. Ayarlar > Geliştirici seçenekleri > **Kablosuz hata ayıklama**'yı aç (Wi-Fi'a bağlı olmalısın).
5. Shizuku'yu aç > **Kablosuz hata ayıklama ile başlat** > **Eşleştir**. Bildirimden eşleştirme kodunu gir, sonra **Başlat**.
6. **3 Parmak SS**'yi aç, **Shizuku izni ver**'e bas. Bildirim iznini de ver.
7. Durum "Hazır ✓" olunca herhangi bir uygulamada dene.

Telefon yeniden başlatılınca Shizuku'yu açıp tekrar **Başlat**'a basman gerekir (root olmayan telefonlarda Android kısıtı).

**Yedek yollar:** Hızlı ayarlar paneline **Bölgesel SS** kutucuğunu ekleyebilir ya da kalıcı bildirimdeki
**Şimdi çek** düğmesini kullanabilirsin.

**Samsung pil ayarı:** Ayarlar > Uygulamalar > 3 Parmak SS > Pil > **Kısıtlanmamış** seç; yoksa One UI servisi bir süre sonra durdurabilir.

## Sorun giderme

Uygulamadaki **Son algılama** satırı her 3 parmak denemesinde ne gördüğünü yazar
(ör. "Reddedildi: parmaklar yan yana değil (aralık 40/10 mm…)"). Ayarlanması gereken bir eşik varsa buradan anlaşılır.

## Derleme

JDK 17 ve Android SDK 35 ile geliştirme APK'sını `./gradlew assembleDebug` komutuyla derleyebilirsin
(Windows'ta `gradlew.bat assembleDebug`). GitHub Actions, `main` ve pull request'lerde bu derlemeyi çalıştırır.
`v*` etiketlerinde GitHub Secrets'taki anahtarı kullanarak imzalı sürüm APK'sını derleme çıktısı olarak saklar.

Kod yapısı:

- `touch/TouchUserService.kt`: Shizuku altında shell yetkisiyle çalışan süreç
- `touch/TouchReader.kt`: dokunmatik aygıtı bulur, ham olayları okur
- `touch/ThreeFingerDetector.kt`: yan yana 3 parmak + basılı tutma algılaması
- `CaptureFlow.kt`: ekran görüntüsü al, kırpma ekranını aç
- `CropActivity.kt` / `CropView.kt`: alan seçme, kaydet/paylaş/kopyala
- `GestureService.kt`: ön plan servisi, Shizuku bağlantısı

## Katkı ve lisans

- [Katkı rehberi](CONTRIBUTING.md)
- [Davranış kuralları](CODE_OF_CONDUCT.md)
- [Güvenlik açığı bildirme](SECURITY.md)
- [MIT lisansı](LICENSE)
