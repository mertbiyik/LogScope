# LogScope Çalışma Yönergeleri

## Teknoloji Yığını

- Java 17+
- Spring Boot 3
- Maven
- PostgreSQL
- Elasticsearch
- RabbitMQ
- React + TypeScript

## Paket Yapısı

Backend kodu sorumluluklara göre aşağıdaki paketlere ayrılır:

- `controller`: HTTP API uç noktaları
- `service`: İş kuralları ve uygulama servisleri
- `repository`: Veri erişimi
- `domain`: Alan modeli ve varlıklar
- `config`: Uygulama ve altyapı yapılandırmaları
- `dto`: Katmanlar arası veri transfer nesneleri

## Test

```sh
./mvnw test
```

## Çalışma Kuralları

- Her görevden önce kısa bir plan sun ve kullanıcı onayını bekle.
- Yeni bağımlılık eklemeden önce kullanıcıya sor.
- Testsiz kod yazma; davranış değişikliklerini uygun testlerle doğrula.
- Secret, parola veya diğer gizli bilgileri koda ya da repoya gömme; bunları güvenli ortam yapılandırmasıyla sağla.
