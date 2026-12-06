# WEXUS-GUARD 2.0.0 — Folia 26.1.2

WexusSMP web magaza entegrasyonu ve JVM heap izleme. Folia 26.1.2 API'si ve Java 25 ile derlenir. Folia uyumlulugu icin global-region, entity ve async scheduler kullanir; BukkitScheduler kullanmaz.

## Komutlar
- `/magaza` — 6 haneli, 5 dakika gecerli web giris kodu olusturur.
- `/wexusram` — JVM heap kullanimini gosterir.

## Kurulum
1. GitHub Actions sekmesinden **WEXUS-GUARD-FOLIA-26.1.2** artifact ZIP dosyasini indir.
2. ZIP icindeki `WEXUS-GUARD-2.0.0.jar` dosyasini sunucunun `plugins` klasorune koyup sunucuyu yeniden baslat.
3. `plugins/WEXUS-GUARD/config.yml` icindeki `api-key` degerini Render'daki `API_KEY` ile ayni yap. Anahtari kimseyle paylasma.
4. Sunucuda PlaceholderAPI kurulu olmali. Bakiye icin Vault ekonomi placeholder'i, kristal icin PlayerPoints placeholder'i varsayilan olarak ayarlidir. Kullandigin eklentilere gore placeholder'lari config.yml icinden degistir.
5. `/magaza` komutuyla kod al; web sitesinde oyuncu giris ekranina yaz.

## Magaza API
- `POST /api/plugin/code`
- `POST /api/plugin/stats`
- `GET /api/plugin/pending`
- `POST /api/plugin/claim`
- `POST /api/plugin/result`

Tum plugin API istekleri `X-Key` basliginda Render `API_KEY` degerini tasir.

## Derleme
GitHub Actions Java 25 ve Maven ile JAR olusturur. Yerel derleme: `mvn clean package`.

## Onemli
- Bu surum Folia 26.1.2 icin hedeflenmistir; eski Minecraft surumleri icin ayni JAR'in calismasi garanti edilmez.
- PlaceholderAPI olmadan bakiye/kristal degerleri 0 gonderilir.
- Web uygulamasinin mevcut satin alma akisi bakiye/kristal dusumunu kendi basina yapmiyor. Gercek tahsilat icin ekonomi/puan eklentisiyle ayrica entegrasyon gerekir.
- Magaza urun komutlari konsoldan calistirilir. Yalnizca guvendigin yoneticiler urun komutu eklemelidir.
