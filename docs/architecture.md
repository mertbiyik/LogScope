# LogScope Mimariye Genel Bakış

## Amaç

LogScope; self-hosted ortamlarda merkezi log toplama, arama ve alarm üretme yetenekleri sunar. Log kabulünü işleme ve sorgulama adımlarından ayırarak API'nin yoğun trafikte de yanıt verebilmesini ve işleme katmanının bağımsız ölçeklenebilmesini hedefler.

## Veri Akışı

```text
Log Kaynakları
      |
      v
Ingestion API
      |
      v
  RabbitMQ
      |
      v
    Worker
      |
      +--------------------+
      |                    |
      v                    v
Elasticsearch          PostgreSQL
      |                    |
      +--------------------+
               |
               v
        Search / Alert UI
```

1. **Ingestion API:** Kaynaklardan gelen log isteklerini doğrular, normalize eder ve RabbitMQ'ya yayınlar. Ağır indeksleme işlemini istek yolunda gerçekleştirmez.
2. **RabbitMQ:** Log olaylarını dayanıklı bir kuyruk üzerinden işleme katmanına taşır; üretici ile tüketici arasında tampon ve gevşek bağlılık sağlar.
3. **Worker:** Kuyruktaki olayları tüketir, zenginleştirir ve arama/indeksleme ile kalıcı ilişkisel veri ihtiyaçları için ilgili depolara işler.
4. **Elasticsearch:** Log içeriklerini indeksler; metin arama, zaman aralığı sorguları, filtreleme ve analitik toplamalar için kullanılır.
5. **PostgreSQL:** Kullanıcılar, projeler, alarm kuralları, alarm durumları ve diğer ilişkisel/işlemsel uygulama verilerini saklar.
6. **Search / Alert UI:** Elasticsearch üzerinden log arama ve inceleme, PostgreSQL'deki tanımlar ve alarm verileri üzerinden alarm yönetimi deneyimini sunar.

## Bileşen Sorumlulukları

| Bileşen | Temel sorumluluk |
| --- | --- |
| Ingestion API | Kimlik doğrulama, şema doğrulama, log kabulü ve kuyruğa yayınlama |
| RabbitMQ | Asenkron teslimat, yük tamponlama ve tüketicilerden yalıtım |
| Worker | Tüketim, dönüşüm, indeksleme ve gereken kalıcı yazmalar |
| Elasticsearch | Log arama, filtreleme ve toplama sorguları |
| PostgreSQL | İlişkisel metadata, yapılandırma ve alarm durumu |
| Search / Alert UI | Arama, görüntüleme ve alarm yönetimi |

## Depolama Ayrımı

Log arama verileri ile uygulamanın ilişkisel verileri ayrı sorumluluklara sahiptir. PostgreSQL, güçlü tutarlılık ve ilişkilerin gerektiği yapılandırma/metadata kayıtları için; Elasticsearch ise yüksek hacimli logların hızlı aranması ve analizi için kullanılır. İki depoya yazılan verilerin sahipliği ve eşleme anahtarları açıkça tanımlanmalıdır.

## İşletme Hususları

- Kuyruk teslimatı ve tüketici yeniden denemeleri nedeniyle Worker işlemleri idempotent tasarlanmalıdır.
- Başarısız mesajlar için yeniden deneme ve ölü mektup kuyruğu yaklaşımı tanımlanmalıdır.
- Ingestion, kuyruk birikimi, Worker gecikmesi ve indeksleme hataları izlenmelidir.
- Elasticsearch ile PostgreSQL arasındaki yazmaların bağımsız başarısız olabileceği kabul edilmeli; eş zamanlılık ve onarım stratejileri ilerleyen mimari kararlarda netleştirilmelidir.
