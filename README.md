# LogScope

[![CI](https://github.com/mertbiyik/LogScope/actions/workflows/ci.yml/badge.svg)](https://github.com/mertbiyik/LogScope/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-17-orange?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.7-6DB33F?logo=springboot&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)

**LogScope** is a self-hosted, centralized log collection, full-text search, and analytics backend built with Spring Boot 3, PostgreSQL, RabbitMQ, and Elasticsearch. It decouples high-throughput log ingestion from indexing via asynchronous message queues, enforces strict multi-tenant isolation and per-project rate limiting, and exposes low-cardinality Prometheus metrics ready for Grafana dashboards.

---

## Architecture Overview

```mermaid
flowchart LR
    Client["Client / Admin"] -->|JWT Bearer| AuthAPI["Auth, Project & API Key API"]
    AuthAPI --> PG[("PostgreSQL 16 + Flyway")]

    Shipper["Log Shipper / Service"] -->|"X-API-Key"| IngestAPI["Log Ingestion API"]
    IngestAPI --> RL["Bucket4j + Caffeine\nRate Limiter (per projectId)"]
    RL -->|"429 Too Many Requests"| Shipper
    RL -->|"202 Accepted"| RMQ_EX["RabbitMQ\nlogscope.logs.exchange"]

    RMQ_EX -->|"logs.ingest"| RMQ_Q["logscope.logs.ingest.queue\n(durable)"]
    RMQ_Q -->|"@RabbitListener + Retry"| Worker["LogIngestionWorker\n(idempotent eventId)"]
    RMQ_Q -.->|"exhausted / invalid"| DLX["logscope.logs.dlx"]
    DLX -.->|"logs.dlq"| DLQ["logscope.logs.dlq"]

    Worker -->|"eventId as _id"| ES[("Elasticsearch 8.18.0\nlogscope-logs")]

    Client -->|"JWT + Ownership Check"| QueryAPI["Search & Stats API"]
    QueryAPI -->|"NativeQuery & Aggregations"| ES

    IngestAPI -.->|"Micrometer"| Metrics["/actuator/prometheus"]
    Worker -.->|"Micrometer"| Metrics
    Metrics --> Prom["Prometheus (optional)"]
    Prom --> Grafana["Grafana (optional)"]
```

---

## Key Features

- **Stateless JWT Authentication:** User registration, BCrypt-hashed credentials, timing-safe login, HS256 JWT issuance (`sub`, `email`, `role`), and authenticated profile retrieval (`/api/v1/auth/me`).
- **Multi-Tenant Project & API Key Lifecycle:** Users can manage their own projects and issue `ls_`-prefixed cryptographically random API keys (plaintext returned once, SHA-256 hash stored in PostgreSQL) with idempotent soft revocation and `lastUsedAt` tracking.
- **Asynchronous Log Ingestion:** Dual Spring Security filter chains strictly separate JWT management APIs from `X-API-Key` ingestion APIs (`POST /api/v1/logs` and root JSON array `POST /api/v1/logs/batch`, 1–100 entries). Both return `202 Accepted` with generated `eventId`(s).
- **Reliable Queue Topology & Idempotent Indexing:** Durable RabbitMQ exchange, ingest queue, dead-letter exchange (`logscope.logs.dlx`), and DLQ (`logscope.logs.dlq`) with exponential retry backoff (`3` attempts, `1s → 2s → 4s`, `default-requeue-rejected: false`). The worker uses `eventId` as the Elasticsearch document `_id` so redeliveries overwrite safely without duplicating documents.
- **Full-Text Search & Log Aggregations:** JWT-secured `GET /api/v1/projects/{projectId}/logs` (`q`, `level`, `service`, `from`/`to`, `page`, `size`, `sortDir`) using `bool.filter` + `bool.must` `NativeQuery`, plus `GET /api/v1/projects/{projectId}/logs/stats` returning `totalCount`, `errorCount` (`ERROR` + `FATAL`), `errorRate`, `byLevel`, `byService`, and `date_histogram` buckets.
- **Per-Project Token Bucket Rate Limiting:** In-memory Bucket4j + Caffeine rate limiter scoped by authenticated `projectId`, charging `1` token for single ingestion and `batch.size()` tokens for batch ingestion, returning `X-RateLimit-Limit`, `X-RateLimit-Remaining`, and `429 Too Many Requests` with `Retry-After`.
- **Observability & Monitoring:** Spring Boot Actuator (`health`, `info`, `prometheus` only; liveness/readiness probes enabled), low-cardinality custom Micrometer metrics (`logscope_logs_ingested_total`, `logscope_logs_indexed_total`, `logscope_logs_failed_total`, `logscope_rate_limit_rejected_total`, `logscope_worker_indexing_duration`), and an optional Prometheus + auto-provisioned Grafana Compose profile.
- **OpenAPI / Swagger UI:** Interactive API documentation at `/swagger-ui.html` supporting both `bearerAuth` (JWT) and `apiKeyAuth` (`X-API-Key`) schemes.

---

## Architectural & Engineering Decisions

- **Polyglot Persistence (ADR 0001):** PostgreSQL stores strongly consistent relational entities (`users`, `projects`, `api_keys`) managed by Flyway (`ddl-auto: validate`, `open-in-view: false`), while Elasticsearch handles full-text search, time-range filtering, and analytics aggregations.
- **Decoupled Ingestion with DLX/DLQ:** API requests never block on Elasticsearch indexing. Transient worker errors retry with exponential backoff; invalid payloads or exhausted retries route to `logscope.logs.dlq` without infinite requeue loops.
- **Deterministic Index Initialization:** `ElasticsearchIndexInitializer` implements `SmartLifecycle` with `phase = 0` so `logscope-logs` explicit `keyword`/`text`/`date` mappings are created *before* RabbitMQ listeners start consuming queued messages.
- **Idempotent Indexing:** Using the ingestion-assigned UUID `eventId` as Elasticsearch `@Id` ensures at-least-once RabbitMQ delivery produces exactly one indexed document per event.
- **Batch-Aware Rate Limiting:** Charging `batch.size()` tokens prevents clients from bypassing per-project quotas with oversized batch arrays while bounded Caffeine caching prevents unbounded memory growth.
- **Security Hygiene & Low-Cardinality Metrics:** Foreign project access returns `404 Not Found` to avoid resource enumeration. API keys are never persisted or listed in plaintext. Custom Prometheus metrics strictly forbid unbounded tags (`projectId`, `apiKey`, `eventId`, `userId`, `message`).

---

## Tech Stack

| Layer | Technology | Version |
| --- | --- | --- |
| Language | Java (Eclipse Temurin) | `17` |
| Framework | Spring Boot | `3.5.7` |
| Security & Auth | Spring Security + JJWT (`jjwt-*`) | `6.5.6` / `0.13.0` |
| Relational DB | PostgreSQL + Flyway | `16-alpine` / Boot BOM |
| Message Broker | RabbitMQ (`management-alpine`) + Spring AMQP | `3` / Boot BOM |
| Search & Analytics | Elasticsearch + Spring Data Elasticsearch | `8.18.0` / Boot BOM |
| Rate Limiting | Bucket4j (`bucket4j_jdk17-core`) + Caffeine | `8.23.0` / Boot BOM |
| Observability | Spring Boot Actuator + Micrometer + Prometheus + Grafana | Boot BOM / `v3.2.1` / `11.5.2` |
| API Docs | Springdoc OpenAPI (`swagger-ui`) | `2.8.9` |
| Testing | JUnit 5, Mockito, Testcontainers (PG, RMQ, ES) | Boot BOM (`1.21.3`) |
| Containerization & CI | Multi-stage Docker + Compose + GitHub Actions | — |

---

## Quick Start

### 1. Full Dockerized Stack

```bash
cp .env.example .env
# Edit .env and replace placeholder passwords and JWT_SECRET (min 32 bytes; e.g. openssl rand -base64 48)
docker compose up --build
```

The Compose stack starts `postgres`, `rabbitmq`, and `elasticsearch` with healthchecks, then starts the containerized `app` service (`non-root` user, JVM container flags, readiness `HEALTHCHECK`).

- **Swagger UI:** `http://localhost:8080/swagger-ui.html` (uses `SERVER_PORT` from `.env`)
- **Health Probes:** `http://localhost:8080/actuator/health/readiness` and `/actuator/health/liveness`
- **RabbitMQ Management UI:** `http://localhost:15672`

### 2. With Optional Monitoring Stack (Prometheus + Grafana)

```bash
docker compose --profile monitoring up --build
```

- **Prometheus:** `http://localhost:9090` (scrapes `app:8080/actuator/prometheus`)
- **Grafana:** `http://localhost:3000` (auto-provisioned Prometheus datasource and **LogScope Overview** dashboard; sign in with `GRAFANA_ADMIN_USER` / `GRAFANA_ADMIN_PASSWORD` from `.env`)

> **Tip:** If you run the Spring Boot app outside Docker (`./mvnw spring-boot:run`), update the target in `monitoring/prometheus.yml` from `app:8080` to `host.docker.internal:<SERVER_PORT>`.

### 3. Local Development Mode (IDE / Maven)

```bash
cp .env.example .env
docker compose up -d postgres rabbitmq elasticsearch
./mvnw spring-boot:run
```

On Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run
```

Spring Boot automatically imports `.env` via `optional:file:.env[.properties]`.

---

## End-to-End API Walkthrough (`curl`)

Set the base URL (replace `8080` if `SERVER_PORT` differs in your `.env`):

```bash
BASE_URL="http://localhost:8080"
```

### 1. Register & Login

```bash
curl -sS -X POST "$BASE_URL/api/v1/auth/register" \
  -H "Content-Type: application/json" \
  -d '{"email":"dev@example.com","password":"StrongPassword123!","fullName":"Dev User"}'

TOKEN=$(curl -sS -X POST "$BASE_URL/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"email":"dev@example.com","password":"StrongPassword123!"}' | jq -r '.accessToken')
```

### 2. Create a Project & Issue an API Key

```bash
PROJECT_ID=$(curl -sS -X POST "$BASE_URL/api/v1/projects" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name":"Checkout Platform","description":"Core payment and order logs"}' | jq -r '.id')

API_KEY=$(curl -sS -X POST "$BASE_URL/api/v1/projects/$PROJECT_ID/api-keys" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name":"checkout-shipper"}' | jq -r '.apiKey')
```

### 3. Ingest Single & Batch Logs (`X-API-Key` -> `202 Accepted`)

```bash
# Single log (consumes 1 token)
curl -i -X POST "$BASE_URL/api/v1/logs" \
  -H "X-API-Key: $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{
    "level": "ERROR",
    "message": "Payment gateway timeout on order 9001",
    "service": "payment-service",
    "timestamp": "2026-12-21T13:10:00Z",
    "traceId": "tr-9001",
    "metadata": {"orderId": 9001, "provider": "stripe"}
  }'

# Batch logs as a root JSON array, 1..100 entries (consumes batch size tokens)
curl -i -X POST "$BASE_URL/api/v1/logs/batch" \
  -H "X-API-Key: $API_KEY" \
  -H "Content-Type: application/json" \
  -d '[
    {"level":"INFO","message":"Order 9002 created","service":"order-service","timestamp":"2026-12-21T13:20:00Z","traceId":"tr-9002"},
    {"level":"FATAL","message":"Database pool exhausted","service":"payment-service","timestamp":"2026-12-21T14:15:00Z","traceId":"tr-9003"}
  ]'
```

### 4. Search Logs & Fetch Aggregated Statistics (`JWT`)

```bash
# Full-text search + filters + pagination
curl -sS "$BASE_URL/api/v1/projects/$PROJECT_ID/logs?q=timeout&level=error&service=payment-service&from=2026-12-21T13:00:00Z&to=2026-12-21T15:00:00Z&page=0&size=20&sortDir=desc" \
  -H "Authorization: Bearer $TOKEN" | jq

# Aggregations & hourly histogram (allowed intervals: 1m, 5m, 15m, 30m, 1h, 6h, 12h, 1d)
curl -sS "$BASE_URL/api/v1/projects/$PROJECT_ID/logs/stats?from=2026-12-21T13:00:00Z&to=2026-12-21T15:00:00Z&interval=1h" \
  -H "Authorization: Bearer $TOKEN" | jq
```

### 5. Health Probes & Prometheus Metrics

```bash
curl -sS "$BASE_URL/actuator/health" | jq
curl -sS "$BASE_URL/actuator/prometheus" | grep '^logscope_'
```

---

## Testing Strategy

The test suite (**81 tests**) covers three layers:

- **Unit Tests:** JWT round-trip/expiry/secret validation, API key hashing & idempotent revocation, auth timing mitigation, project ownership, log normalization, worker mapping/retry/DLQ rejection, query validation & aggregation mapping, token bucket rate limiting (`Clock`-driven refill & batch cost), index initializer lifecycle ordering, and low-cardinality Prometheus scrape assertions.
- **Web & Security Slice Tests (`@WebMvcTest`):** Dual security filter chains (JWT vs. `X-API-Key`), `400` validation errors, `401`/`403`/`404`/`409`/`429` `ErrorResponse` contracts, rate-limit headers, and Actuator endpoint exposure rules.
- **Testcontainers Integration Tests (Docker required):**
  - `RepositoryIntegrationTest` — Flyway V1+V2 migrations, Hibernate `ddl-auto: validate`, unique constraints, and cascading deletes on PostgreSQL 16.
  - `LogScopeFlowIntegrationTest` — Full auth, cross-user `404` isolation, and API key lifecycle.
  - `LogIngestionIntegrationTest` — Real RabbitMQ queue publication, JSON payloads, `lastUsedAt` updates, and post-revoke rejection.
  - `LogPipelineIntegrationTest` — Full PostgreSQL + RabbitMQ + Elasticsearch `8.18.0` pipeline, explicit index mapping verification, idempotent duplicate `eventId` delivery, tenant isolation, and poison-message DLQ routing.
  - `RateLimitAndObservabilityIntegrationTest` — End-to-end `429` throttling, health probes, and `/actuator/prometheus` low-cardinality metric verification.

Run the entire suite (requires Docker running for Testcontainers):

```bash
./mvnw test
```

> On Windows PowerShell use `.\mvnw.cmd test`.

---

## Future Roadmap

- Alerting rules engine (threshold/pattern matching) with webhook and email notifications
- Distributed rate limiting backed by Redis for multi-instance API deployments
- Kubernetes / Helm deployment manifests and index lifecycle management (ILM) policies
- React + TypeScript web dashboard for interactive log search, analytics, and alert management
