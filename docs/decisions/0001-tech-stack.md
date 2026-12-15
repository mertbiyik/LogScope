# 0001: PostgreSQL ve Elasticsearch'ün Birlikte Kullanılması

- **Durum:** Kabul edildi
- **Tarih:** 2026-12-15

## Bağlam

LogScope'un iki farklı veri ihtiyacı vardır:

1. Kullanıcılar, projeler, erişim bilgileri, alarm kuralları ve alarm durumları gibi ilişkisel, tutarlı ve işlemsel uygulama verileri.
2. Yüksek hacimli, zaman odaklı log kayıtları üzerinde hızlı metin arama, filtreleme ve analitik toplamalar.

Bu ihtiyaçların tamamını tek bir veritabanına yüklemek, ya işlemsel modelden ya da arama ve ölçekleme yeteneklerinden ödün verilmesine yol açar.

## Karar

PostgreSQL ve Elasticsearch birlikte kullanılacaktır:

- **PostgreSQL**, uygulamanın ilişkisel verileri ve işlemsel kayıtları için kullanılacaktır. Veri bütünlüğü, ilişkiler, işlemler ve güçlü sorgulama desteği bu verilerin temel gereksinimlerini karşılar.
- **Elasticsearch**, log içeriklerinin indekslenmesi, tam metin arama, zaman/filtre tabanlı sorgular ve analitik toplamalar için kullanılacaktır. Ters indeks mimarisi ve yatay ölçeklenebilir yapısı log arama yüküne uygundur.

Log kabulü ile indeksleme RabbitMQ üzerinden ayrılacak; Worker, olayları arama ve uygulama verisi sorumluluklarına göre ilgili sistemlere işleyecektir.

## Sonuçlar

### Olumlu

- Her veri türü, güçlü olduğu iş yüküne uygun bir depoda tutulur.
- İlişkisel uygulama verileri için açık şema, bütünlük ve işlem desteği korunur.
- Log arama ve analitik sorgular, uygulamanın işlemsel veritabanından yalıtılır.
- Arama altyapısı ile ilişkisel depolama ihtiyaçlarına göre ayrı ölçeklenebilir.

### Olumsuz ve Dikkat Edilecek Noktalar

- İki veri deposunun kurulumu, izlenmesi, yedeklenmesi ve yükseltilmesi ek operasyonel yük getirir.
- Depolar arasında çift yazma, dağıtık bir işlem değildir; kısmi hata ve geçici tutarsızlık senaryoları ele alınmalıdır.
- Veri sahipliği, ortak kimlikler, yeniden indeksleme ve onarım süreçleri açıkça tanımlanmalıdır.
- Elasticsearch'teki verilerin saklama süresi ile PostgreSQL'deki ilişkili kayıtların yaşam döngüsü birlikte yönetilmelidir.
