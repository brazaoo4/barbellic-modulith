# Barbellic Modulith (`barbellic-modulith`)

An event-driven strength training analytics platform, Hevy workout sync engine, progression tracker, and AI coaching assistant — built as a **Spring Modulith** reference architecture (`backend/`) with a **Next.js 16 PWA** frontend (`frontend/`).

## App Showcase

[![Three Barbellic mobile screens: the dashboard with training load and weekly volume, bench press progression with a chart and next target, and a workout review with flagged sets.](docs/assets/app-showcase.webp)](docs/assets/app-showcase.webp)

Captured with sample workout data. Select the image to view it full size.

---

## Introduction & Motivation

### Why I Built This
I wanted a practical, domain-driven project built around my own strength-training data (syncing workouts from Hevy, tracking estimated 1RM and ACWR workload, and catching logging typos like `225kg` instead of `22.5kg`) while practicing production-style Java and Spring architecture end-to-end.

### Why These Technologies
- **Java 25 & Spring Modulith:** Enforces strict compile-time and test-time module boundaries (`identity`, `ingestion`, `progression`, `coach`, `notification`) inside a single deployable unit, avoiding premature microservice complexity while taking advantage of Java 25 records and virtual threads.
- **PostgreSQL, Flyway & Apache Kafka (Transactional Outbox):** Keeps business state and domain events atomic in one database transaction before relaying asynchronously to Kafka with dead-letter topic (`.dlt`) isolation.
- **MongoDB, Redis, Resilience4j & Spring AI:** Uses purpose-built stores where they fit best (MongoDB for AI coaching context/reports, Redis for token/dashboard caching), wraps external Hevy/AI calls with circuit breakers and rate limiters, and supports multiple AI providers (`Gemini`, `Groq`, `OpenAI`, `Ollama`, or `PROMPT_PACK_ONLY`).
- **Next.js 16 PWA:** Provides a responsive, offline-capable frontend proxied cleanly to the Spring Boot API.

### How AI Was Used
Most of the backend codebase was written by me—including the core domain logic, module boundaries, data contracts, security/encryption design, and verification—with AI coding assistants used selectively for scaffolding, exploring Spring Modulith 2.1 / Spring AI / Resilience4j patterns, expanding test coverage, and drafting documentation. The Next.js frontend was completely built by AI under my direction.

### Goals & What's Next
The main goal of `barbellic-modulith` was to serve as a hands-on reference architecture for modular monoliths, event-driven outbox pipelines, and resilient API ingestion. Because running PostgreSQL, MongoDB, Redis, and Kafka together is intentionally heavyweight for a personal workout tracker, **I plan to follow this up with a simplified, more realistic version** that keeps the core analytics and clean modular structure with a leaner infrastructure footprint for everyday self-hosting.

---

## Architecture Overview

Barbellic is structured as a modular monolith (`backend/`) paired with a standalone Next.js App Router PWA (`frontend/`), backed by four specialized infrastructure services in `compose.yaml`:

```text
Next.js 16 PWA (:3000) ──(/api/* proxy)──▶ Spring Boot 4.2 / Modulith (:8080)
                                              ├── PostgreSQL 16  (identity, ingestion, progression, outbox)
                                              ├── MongoDB 8      (AI coach reports, athlete context, settings)
                                              ├── Redis 7        (Hevy token vault, dashboard cache)
                                              └── Apache Kafka   (KRaft event bus + .dlt dead-letter topics)
```

### Backend Modules (`backend/src/main/java/com/barbellic/`)

| Module | Responsibilities |
|---|---|
| `identity` | Cookie-backed JWT auth (`bb_access_token`, `bb_refresh_token`), refresh rotation with replay-family revocation, SPA CSRF (`X-XSRF-TOKEN`), registration toggle, `@CurrentUser` resolution. |
| `ingestion` | Hevy sync (`OAUTH_CREDENTIALS` with Playwright reCAPTCHA support, `PRO_API_KEY`, `CSV_IMPORT` stub), AES-256-GCM encrypted token vault, non-blocking jittered virtual-thread poller, Resilience4j `@CircuitBreaker` + `@RateLimiter`. |
| `progression` | Estimated 1RM (e1RM) & ACWR workload tracking, equipment-agnostic ±25% outlier/anomaly detection with user override feedback loop, per-exercise unilateral toggle with historical e1RM recalculation, weekly volume, and body measurements. |
| `coach` | Spring AI coaching pipeline supporting `PROMPT_PACK_ONLY`, Gemini, Groq, OpenAI, and Ollama; circuit-breaker fallback, interactive coach chat, standalone Prompt Pack export, and MongoDB athlete context logs. |
| `notification` | Event-driven fan-out to Telegram (MarkdownV2 + inline anomaly-resolution webhook) and Discord (SSRF-hardened webhooks). |
| `shared` | Unified AES-256-GCM encryption (`AesGcmSecretEncryptor`), cross-module events, and RFC 7807 `ProblemDetail` error handling. |

### Frontend (`frontend/`)

- **Stack**: Next.js 16 (App Router, Turbopack, standalone output), React 19, TypeScript, Tailwind CSS 4.
- **Features**: Dashboard with ACWR & lift focus, paginated workouts & workout detail, exercise time-series charts with plain-English trend/target explanations, unilateral lift toggle, anomaly resolution, body measurements, interactive AI coach review/chat panel, and offline PWA support (`/offline`).

---

## Tech Stack

- **Backend**: Java 25 (virtual threads), Spring Boot 4.2.0, Spring Modulith 2.1.1, Spring AI 2.1.0, Spring Security 7.2.0, Flyway, Resilience4j, Playwright
- **Frontend**: Next.js 16, React 19, Tailwind CSS 4, Vitest, Testing Library, Playwright
- **Infrastructure**: PostgreSQL 16, MongoDB 8, Redis 7, Apache Kafka 3.9 (KRaft), Kafka UI (`:8085`)

---

## Local Quickstart

### 1. Configure Environment

```bash
cp .env.example .env
```

Generate a 32-byte Base64 encryption key and update `.env`:

```bash
openssl rand -base64 32
```

Set `POSTGRES_PASSWORD`, `MONGO_PASSWORD`, `MONGO_URI`, `REDIS_PASSWORD`, and `BARBELLIC_ENCRYPTION_KEY` in `.env`.  
For plain HTTP local development, set `BARBELLIC_COOKIE_SECURE=false`.

### 2. Start Infrastructure

```bash
docker compose up -d
```

This starts PostgreSQL (`:5432`), MongoDB (`:27017`), Redis (`:6379`), Kafka (`:9092`), and Kafka UI (`:8085`).

### 3. Run the Backend

```bash
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

The API listens on `http://localhost:8080`.

### 4. Run the Frontend

```bash
cd frontend
npm install
npm run dev
```

The PWA listens on `http://localhost:3000` and proxies `/api/*` to `http://localhost:8080` (configurable via `BACKEND_INTERNAL_URL`).

---

## Testing & Verification

```bash
# Backend (JUnit 5 + Spring Modulith + Testcontainers)
cd backend && ./mvnw test

# Frontend (typecheck, lint, unit tests, production build)
cd frontend && npm run typecheck && npm run lint && npm test && npm run build

# Frontend E2E (Playwright)
cd frontend && npm run test:e2e
```
