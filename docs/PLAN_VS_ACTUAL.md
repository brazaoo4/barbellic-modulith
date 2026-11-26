# Barbellic: Plan vs Actual Code

Compares the original architecture/backlog plans with the current backend state in `backend/`, `compose.yaml`, `.env.example`, and `.gitignore` after Epics 1–5 and Pre-Epic 6 hardening Missions 1–7.
All findings below were verified directly against source files, Flyway migrations `V1`–`V7`, Compose config, and executed JUnit/Testcontainers runs.

Legend: ✅ matches plan · 🔀 differs from plan (implemented, different contract/design) · ⏸️ deferred / scope-decision item · ❌ not started yet (Epic 6/7)

---

## 1. Summary

| Epic | Plan | Reality |
|---|---|---|
| 1 Bootstrap & Modulith | Compose stack, Boot 4.x, boundary tests | ✅ Done (`Spring Boot 4.2.0`, `ModularityTests` enforced) |
| 1.5 Identity & connections | Auth, `@CurrentUser`, Hevy link, Telegram handshake | ✅ Done + hardened (`bb_*` cookies, SPA CSRF, RFC 7807 `ProblemDetail`) |
| 2 Hevy ingestion | Strategies, token vault, client, poller | ✅ Done + hardened (non-blocking `JitteredWorkoutPoller`, `HevyUpstreamUnavailableException`). ⏸️ CSV import stays stubbed |
| 3 Progression | Migrations, outliers, math, dashboard, read APIs | ✅ Done + Pre-Epic 6 read APIs (`V7`, workouts/exercise detail, weekly volume, body measurements). ⏸️ Routine push-back & muscle radar deferred |
| 4 AI coach | Mongo context, prompt pack, Spring AI | ✅ Done + `workoutStartedAt` volume bucketing & clean `CallNotPermittedException` fallback |
| 5 Notification hub | Router, Telegram, Discord | ✅ Done + `AnomalyFeedbackConsumer`, `DiscordNotificationAdapter` SSRF/6,000-char hardening, HTTP client timeouts |
| 6 Next.js PWA | Entire frontend | ❌ Not started (no `frontend/` yet; ready for handoff) |
| 7 Observability, CI/CD, polish | Prometheus, Grafana, OTel, Actions, Docker, ADRs, README | ❌ Not started (`compose.yaml` + `mvn` actuator/resilience4j metrics present; full Epic 7 stack remains) |

---

## 2. Platform and tooling

| Item | Plan | Actual | |
|---|---|---|---|
| Spring Boot | 4.1 (initial docs) | **4.2.0** (`spring-boot-starter-parent`) | 🔀 |
| Java & Spring Modulith | Java 25, Modulith 2.x | Java **25 LTS**, Spring Modulith **2.1.1**, Spring AI **2.1.0**, Spring Security **7.2.0**, Jackson **3** (`tools.jackson.*`) | ✅ |
| Virtual threads | Enabled | Enabled (`spring.threads.virtual.enabled: true`) + bounded virtual-thread poll workers (`Semaphore(4)`) | ✅ |
| Flyway | Global shared sequence | **`V1`–`V7`**: V1 identity, V2 ingestion, V3 modulith outbox, V4 sync state, V5 progression, V6 notification, **V7 progression read indexes** | ✅ |
| Compose & Env Hygiene | Services + `.env` | Postgres 16, Mongo 8, Redis 7, Kafka `3.9.0`, `provectuslabs/kafka-ui:v0.7.2`; `.env.example` + fail-fast `${VAR:?...}` / removed default secrets in `application.yaml` & `compose.yaml` | ✅ |
| Resilience4j on Boot 4.2 | `@RateLimiter` + `@CircuitBreaker` | **`resilience4j-spring-boot3:2.2.0`**: `@CircuitBreaker` (`hevyApi`, `llmApi`), `@RateLimiter` (`hevyApi`), AOP proxies & metrics verified active at runtime; Actuator health indicators skip due to Boot 4 `HealthIndicator` package relocation | 🔀 |
| Playwright | Headless Chromium reCAPTCHA | Present (`PlaywrightRecaptchaProvider`) | ✅ |
| Lombok | Banned | Not used | ✅ |
| `docs/` & `backend/mvnw` | Tracked docs + executable wrapper | `docs/` un-ignored in `.gitignore` (`docs/*.local.md` excluded); `backend/mvnw` marked `chmod +x` (`100755`) | ✅ |

---

## 3. Architecture & cross-cutting reality

| Area | Original Doc Assumption | Actual Code State |
|---|---|---|
| Kafka topics | 5 topics | **6 domain topics + 6 `.dlt` topics** (`hevy.workouts.synced`, `hevy.workouts.analyzed`, `hevy.coach.report.ready`, `hevy.system.alert`, `hevy.athlete.reply.received`, `hevy.anomaly.feedback`) via `@RetryableTopic(attempts = "3", dltTopicSuffix = ".dlt")` keyed by `userId` 🔀 |
| Event package layout | Everything in `shared` | Domain events live in owning module `*.event` packages (`ingestion.event`, `progression.event`, `coach.event`); `shared.event` holds `InboundAthleteReplyEvent` & `AnomalyFeedbackEvent` 🔀 |
| Facade classes | `IdentityFacade`, `ProgressionFacade` | **Do not exist.** Controllers live in `*.internal.controller`; `identity` exports `AuthenticatedUser`, `@CurrentUser`, `Role` 🔀 |
| AES-256-GCM crypto | Unified shared encryptor | **Unified in `com.barbellic.shared.crypto.AesGcmSecretEncryptor`** (duplicate `AesGcmTokenEncryptor` removed); startup validates non-blank, valid Base64 32-byte keys ✅ |
| Cookie & CSRF contract | `hc_access_token` / CSRF disabled | **`bb_access_token`** / **`bb_refresh_token`** (`Secure=true` prod default, `false` in `local`/test); **SPA CSRF active** (`CookieCsrfTokenRepository.withHttpOnlyFalse()`, `X-XSRF-TOKEN` required on cookie mutations, `Authorization: Bearer` + login/register/Telegram webhook exempt) ✅ |
| Error format | Mixed / plain-text in `AuthController` | **RFC 7807 `ProblemDetail` everywhere** via `GlobalExceptionHandler` & `AuthController` (`403 registration-disabled`, `409` conflicts, `503` Hevy upstream unavailable) ✅ |
| Redis usage | Module Redis repositories | Spring Data Redis repositories disabled globally (`spring.data.redis.repositories.enabled: false`); modules use `StringRedisTemplate` directly 🔀 |
| Roles | `Set<Role>` | Single `Role` enum (`ROLE_USER` or `ROLE_ADMIN`) on `AuthenticatedUser` 🔀 |

---

## 4. Identity (`identity`)

- Register, login, refresh rotation + replay-family revocation, logout, and `GET /api/v1/auth/me` are all implemented and tested.
- `barbellic.auth.registration-enabled=false` returns RFC 7807 `403 Forbidden` (`RegistrationDisabledIntegrationTest`).
- `CookieBearerTokenResolver` resolves `Authorization: Bearer` header first, falling back to `bb_access_token` cookie.
- Integration tests use `TestCsrfSupport.spaCsrf()` alongside real `CookieCsrfTokenRepository` without mutating `CsrfFilter`.

---

## 5. Ingestion (`ingestion`)

- Sealed `HevyAuthStrategy` (`OAuthCredentialAuth`, `ProApiKeyAuth`, `CsvImportAuth`) maps to `AuthType` (`OAUTH_CREDENTIALS`, `PRO_API_KEY`, **`CSV_IMPORT`** — not `CSV_ONLY`).
- `HevyApiClient` supports `/v1/workouts` (PRO API) and web endpoints (`/user/account`, `/user_workouts_paged`, `/refresh_token`). `PUT /v1/routines/{id}` is absent (deferred).
- **Non-blocking polling:** `JitteredWorkoutPoller` schedules deferred poll cycles (`TaskScheduler`, 15–240 s jitter) on virtual threads bounded by `Semaphore(4)` instead of sleeping on the cron thread.
- **Resilient fallback:** `ResilientHevyClient.hevyFallback` rethrows `HevyReauthRequiredException` and otherwise throws `HevyUpstreamUnavailableException` so `HevySyncService` does **not** advance `lastSyncedAt` during upstream outages, while `POST /api/v1/connections/hevy/sync` returns `503`.
- **Status metadata:** `GET /api/v1/connections/hevy/status` and `POST /api/v1/connections/hevy` return `{ status, authType, lastSyncedAt, errorMessage }`.
- ⏸️ **CSV import** remains stubbed (`CsvImportAuth(null)` -> `SKIPPED_CSV`); no upload/parser endpoint exists yet.

---

## 6. Progression (`progression`)

- **Outlier math & clean volume:** `PlateauAnalyzer` runs an **equipment-agnostic** ±25% deviation check against the prior 4 clean sessions (`OUTLIER_THRESHOLD_PCT = 25.0`, `MIN_BASELINE_SESSIONS = 4`). Non-warmup sets flagged `is_anomaly = true` are excluded from `workouts.total_volume_kg` (`Workout.recalculateCleanVolumeKg()`), ACWR ratios, best e1RM, and trend classification (`TrendStatus.GAINING`, `PLATEAU`, `DECLINING`, **`INSUFFICIENT`**).
- **Closed anomaly loop:** `AnomalyFeedbackConsumer` consumes `hevy.anomaly.feedback`, delegates to `ProgressionDashboardService.resolveWorkoutExerciseAnomaly`, updates `workout_sets.is_anomaly` + `WorkoutAnomalyOverride` + `workouts.total_volume_kg` + `exercise_progression_states`, and evicts `cache:dashboard:{userId}` via `afterCommit()`.
- **Full read & mutation endpoints:**
  - `GET /api/v1/progression/dashboard` (projection-based queries; N+1 lazy `w.getSets()` removed)
  - `GET /api/v1/progression/workouts` (`hasAnomalies` filter, native pagination with `V7` indexes)
  - `GET /api/v1/progression/workouts/{workoutId}` (`WorkoutDetailResponse` grouped exercises/sets)
  - `PATCH /api/v1/progression/workouts/{workoutId}/exercises/{exerciseId}/anomaly` (+ `/sets/{setId}/anomaly` alias)
  - `GET /api/v1/progression/exercises/{exerciseId}` (`ExerciseDetailResponse` with chronological sessions + flagged sessions)
  - `GET /api/v1/progression/volume/weekly` (zero-filled UTC Monday buckets)
  - `GET/POST/DELETE /api/v1/progression/body-measurements` (backed by `V5` `body_measurements`, tenant-isolated)
- ⏸️ **Muscle-group radar** and **routine push-back (`apply-progression`)** are not built and await scope decision before Epic 6 implementation.

---

## 7. Coach (`coach`)

- Mongo documents: `athlete_context_logs`, `ai_coaching_reports`, `ai_coach_settings`.
- Historical volume fix: `WorkoutAnalyzedEvent` and `AiCoachingReportDocument` carry `workoutStartedAt` (`effectiveWorkoutStartedAt()` falls back to `generatedAt` for older docs), and `VolumeTrendSummary` buckets 7-day/28-day volume using `workoutStartedAt`.
- Circuit-breaker fallback: `CoachPipelineService.processWorkoutAnalyzed` catches `CallNotPermittedException` cleanly and falls back to `PROMPT_PACK_ONLY` (`LlmCircuitBreakerOpen`).
- Endpoints: `/status`, `/workouts/{workoutId}/report`, `/workouts/{workoutId}/prompt-pack`, `GET/POST /context`, `GET/PUT/DELETE /api/v1/admin/coach/settings`.

---

## 8. Notification (`notification`)

- `NotificationRouterService` fans out to `TelegramNotificationAdapter` (MarkdownV2 + inline buttons) and `DiscordNotificationAdapter` (`@ConditionalOnProperty("barbellic.channels.discord.enabled")`).
- Telegram webhook is **`POST /api/v1/webhooks/telegram`** verified via constant-time `X-Telegram-Bot-Api-Secret-Token` comparison and publishes both `InboundAthleteReplyEvent` and `AnomalyFeedbackEvent`.
- **Discord hardening:** `DiscordWebhookValidator` validates HTTPS/host/numeric ID/token and blocks loopback/private/link-local IPs at both configuration (`PUT /api/v1/connections/discord`) and outbound send time; `DiscordMessageFormatter` enforces Discord's 6,000-character embed budget; `DiscordNotificationAdapter`, `TelegramClientConfig`, and `HevyClientConfig` configure bounded connect/read HTTP timeouts via `JdkClientHttpRequestFactory`.
