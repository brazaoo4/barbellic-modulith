# Barbellic Product Backlog

---

This backlog sequences the implementation of the Barbellic modular monolith and its Next.js PWA.

---

## Epic 1: Monorepo Bootstrap, Infrastructure & Modulith Foundation

Build the repository skeleton, local container stack, and automated architecture tests before writing domain code.

### Story 1.1: Monorepo & Docker Compose Setup

- **Task 1:** Initialize Git repository with root .gitattributes (frontend/** linguist-vendored), .gitignore, and directory structure for backend and frontend.

- **Task 2:** Author root compose.yaml spinning up Apache Kafka 3.9 in KRaft mode, PostgreSQL 16, MongoDB 8, Redis 7, and Kafka UI with healthchecks and resource limits.

**Definition of Done:** Running docker compose up -d starts all infrastructure containers cleanly under 2.5 GB of total RAM.

### Story 1.2: Spring Boot 4 & Polyglot Datasource Configuration

- **Task 1:** Generate the Spring Boot 4.0 Maven project using Java 25, adding dependencies for Spring Modulith, Spring Kafka, Spring Security 7 (including OAuth2 Resource Server), JPA, MongoDB, Redis, Flyway, and JSpecify.

- **Task 2:** Configure virtual threads (spring.threads.virtual.enabled=true) and scope repository scanning annotations so JPA repositories are scoped to their owning modules (`identity`, `ingestion`, `progression`, and `notification`), MongoDB stays in `coach`, and Redis repositories are scoped to the modules that use Redis (`identity`, `ingestion`, `progression`, and `notification`).

**Definition of Done:** Application boots against the Docker Compose stack with zero bean conflicts.

### Story 1.3: Modulith Boundary Verification & Null Safety

- **Task 1:** Add package-info.java files with @NullMarked and @ApplicationModule to identity, ingestion, progression, coach, and notification.

- **Task 2:** Write ModularityTests.java executing ApplicationModules.of(BarbellicApplication.class).verify() and Documenter to auto-generate C4 module diagrams under target.

**Definition of Done:** Running ./mvnw test verifies module boundaries and outputs PlantUML diagrams.

---

## Epic 1.5: Native Identity, Spring Security 7 & Connections Hub (`identity`)

Implement native Barbellic user accounts, JWT cookie authentication, and third-party account-linking workflows.

### Story 1.5.1: Native User Registration, Argon2 Hashing & JWT Cookies [COMPLETED]

- **Task 1:** [x] Create the `identity` module with Flyway migration `V1__init_identity_schema.sql` for the `app_users` table, including a configurable `barbellic.auth.registration-enabled=true` flag so self-hosters can disable public signups after creating their own account.
- **Task 2:** [x] Implement `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, and `POST /api/v1/auth/logout` using `Argon2PasswordEncoder`, Nimbus `JwtEncoder` (RSA-256 key pair), and Redis-backed refresh-token rotation.

**Definition of Done:** Logging in sets `bb_access_token` and `bb_refresh_token` `HttpOnly` cookies; reusing an old rotated refresh token invalidates the entire token family in Redis. Verified via `AuthControllerIntegrationTest`.

### Story 1.5.2: Spring Security 7 FilterChain & `@CurrentUser` Annotation

- **Task 1:** Configure `SecurityFilterChain` using Spring Security 7 Lambda DSL, disabling CSRF for stateless API routes or configuring `CookieCsrfTokenRepository`, and wiring a custom `BearerTokenResolver` that reads `bb_access_token` from cookies (with optional header fallback).
- **Task 2:** Create a custom `@CurrentUser` meta-annotation (`@AuthenticationPrincipal`) so controller methods in `progression`, `coach`, or `ingestion` can inject `AuthenticatedUser user` without coupling to `identity` internals.
- **Task 3:** Enable method-level authorization and apply role- and ownership-aware checks to protected operations so users cannot access another user's workouts, connections, or coaching data.

**Definition of Done:** `@WebMvcTest` with `@WithMockUser` and integration tests verify unauthenticated requests receive `401 Unauthorized` and User A cannot access User B's workout endpoints (`403 Forbidden` or `404 Not Found`).

### Story 1.5.3: Hevy Connection Linking & Unlinking Flow (`ingestion`)

- **Task 1:** Create the `hevy_connections` table and expose `POST /api/v1/connections/hevy` (accepting OAuth credentials or a PRO API key), `GET /api/v1/connections/hevy/status`, and `DELETE /api/v1/connections/hevy`.
- **Task 2:** Update the 30-minute background poller in `ingestion` to query `hevy_connections WHERE connection_status = 'CONNECTED'` and emit `WorkoutSyncedEvent` containing the native Barbellic `UUID userId`.
- **Task 3:** If a user's Hevy refresh token is revoked and renewal fails, update `connection_status` to `NEEDS_REAUTH` and publish a `SystemAlertEvent` so the user is notified through Telegram or the PWA to reconnect Hevy.

**Definition of Done:** A newly registered Barbellic user starts with zero connections, links their Hevy account in Settings, and triggers an initial historical workout sync tagged with their `userId`.

### Story 1.5.4: Telegram Deep-Link Handshake & Connections Settings UI

- **Task 1:** Implement `POST /api/v1/connections/telegram/initiate` in `notification` to store a 10-minute Redis link token (`tg:link:{token} -> userId`) and return the Telegram bot deep-link URL.
- **Task 2:** Update `TelegramWebhookController` to intercept `/start {token}` commands, resolve the `userId` from Redis, persist the `notification_connections` row with the user's `chat_id`, and reply `✅ Connected to your Barbellic account!`.
- **Task 3:** Build a **Settings → Connections** page in the Next.js PWA displaying connection cards for **Hevy** (Connected / Needs Re-auth / Disconnect), **Telegram** (one-click Connect button and status badge), **Discord** (webhook input), and **AI Provider** (Ollama / Groq / OpenAI / Prompt-Pack mode).

**Definition of Done:** A user can log into Barbellic with a native account, link and unlink Hevy and Telegram independently from the Connections tab, and retain all historical workout data after disconnecting Hevy.


---

## Epic 2: Hevy Auth Bypass & Jittered Ingestion (`ingestion`)

Connect to Hevy without requiring a paid PRO subscription and publish workout events to Kafka reliably.

### Story 2.1: Sealed Auth Strategy & Playwright OAuth2 Bypass

- **Task 1:** Create public sealed interface HevyAuthStrategy permits OAuthCredentialAuth, ProApiKeyAuth, CsvImportAuth in ingestion.domain.

- **Task 2:** Implement PlaywrightRecaptchaProvider using Playwright for Java (com.microsoft.playwright) to launch headless Chromium on login, obtain a reCAPTCHA v3 token, and exchange Hevy credentials for OAuth2 tokens.

**Definition of Done:** Unit and WireMock tests confirm successful token extraction from simulated Hevy OAuth2 responses.

### Story 2.2: AES-256 Token Vault & Auto-Refresh Interceptor

- **Task 1:** Implement AesGcmTokenEncryptor using javax.crypto.Cipher to encrypt access and refresh tokens before saving them to Redis (auth:token:{userId}).

- **Task 2:** Build a client request interceptor that automatically refreshes expired access tokens using the stored refresh token without relaunching Playwright.

**Definition of Done:** Redis stores only ciphertext, and 401 responses trigger an automatic token refresh retry.

### Story 2.3: Declarative Hevy Client & Resilience4j Protection

- **Task 1:** Define HevyApiClient using Spring Boot 4 @HttpExchange interfaces (@GetExchange("/v1/workouts"), @PutExchange("/v1/routines/{id}")).

- **Task 2:** Wrap the client with Resilience4j @RateLimiter and @CircuitBreaker to prevent IP bans from Hevy's servers.

**Definition of Done:** WireMock integration tests verify circuit breaker opens after consecutive 429 or 503 responses.

### Story 2.4: Jittered 30-Minute Poller & Kafka Outbox Producer

- **Task 1:** Create a scheduled task running every 30 minutes with a random jitter delay between 15 and 240 seconds to avoid top-of-the-hour polling spikes.

- **Task 2:** Compare fetched workout IDs and timestamps against Redis sync:hash:{userId}; publish new or modified workouts as WorkoutSyncedEvent to hevy.workouts.synced.

**Definition of Done:** @ApplicationModuleTest with Testcontainers (Kafka + Redis) proves new workouts emit exactly one Kafka event.

---

## Epic 3: Multi-Vendor Progression Engine & Routine Sync (`progression`)

Persist relational workout data, separate gym equipment brands, compute strength trends, and update Hevy routines.

### Story 3.1: Flyway Migrations & Idempotent Kafka Consumer

- **Task 1:** Write V1__init_progression_schema.sql creating tables for equipment vendors, exercise templates, workouts, sets, body measurements, and progression snapshots.

- **Task 2:** Build a @KafkaListener on hevy.workouts.synced with @RetryableTopic(attempts = "3") that upserts workouts idempotently and routes poison messages to a Dead Letter Queue.

**Definition of Done:** Replaying the same WorkoutSyncedEvent twice updates the existing workout without duplicating sets.

### Story 3.2: Multi-Vendor Equipment Profiles

- **Task 1:** Implement CRUD logic and auto-assignment rules (matching workout title tags or gym schedule) so exercises performed at different gyms link to separate equipment_vendors rows.

- **Task 2:** Ensure PR detection and historical charts filter by vendor_id so an 80 kg stack at Gym A never skews a 110 kg stack at Gym B.

**Definition of Done:** Unit tests confirm identical exercise templates tracked under two vendors maintain independent PRs and progression states.

### Story 3.3: Pure Domain Math (Brzycki e1RM, ACWR & 5-Session Plateau Detector)

- **Task 1:** Implement Brzycki e1RM ($Weight \times (36 / (37 - Reps))$) and Acute:Chronic Workload Ratio (7-day volume divided by 28-day rolling average) using pure Java records and switch pattern matching.

- **Task 2:** Implement the configurable 5-session trend analyzer comparing the first half of recent sessions against the second half to classify exercises as GAINING (>2 kg or >2 reps), PLATEAU ($\pm 0.5\text{ kg}$ and $\pm 1\text{ rep}$), or DECLINING.

- **Task 3:** Calculate recommended next-session weights and publish WorkoutAnalyzedEvent to hevy.workouts.analyzed.

**Definition of Done:** 100% line and branch coverage on the domain math package using JUnit 5 @ParameterizedTest and Instancio.

### Story 3.4: Parallel Dashboard API & 1-Click Routine Pushback

- **Task 1:** Expose versioned controllers (@GetMapping(value = "/api/dashboard", version = "1")) using Java 25 StructuredTaskScope.ShutdownOnFailure to query Postgres stats and Redis caches concurrently.

- **Task 2:** Expose POST /api/routines/{id}/apply-progression to push recommended weights directly back into the user's Hevy routine.

**Definition of Done:** Controller slice tests pass using Spring Boot 4 @MockitoBean and @WebMvcTest.

---

## Epic 4: AI Coach, Context Memory & Zero-Key Exporter (`coach`)

Combine quantitative workout metrics with qualitative athlete notes to generate AI coaching or portable prompt packs.

### Story 4.1: MongoDB Athlete Context Store

- **Task 1:** Create AthleteContextDocument and AiCoachingReportDocument repositories in MongoDB with TTL and compound indexes on userId and createdAt.

- **Task 2:** Consume InboundAthleteReplyEvent from Kafka so whenever a user replies on Telegram or the PWA (such as reporting poor sleep or shoulder pain), the note is stored in MongoDB.

**Definition of Done:** Testcontainers MongoDB test verifies subjective notes persist and query cleanly over a 14-day sliding window.

### Story 4.2: Zero-Key Markdown Prompt Pack Generator

- **Task 1:** Build a deterministic template engine that compiles the latest WorkoutAnalyzedEvent, 4-week volume trends, plateau badges, and recent MongoDB athlete notes into a token-efficient Markdown prompt.

- **Task 2:** Expose GET /api/coach/workouts/{id}/prompt-pack so users without paid LLM keys can copy and paste the prompt directly into ChatGPT, Claude, or Gemini.

**Definition of Done:** Generated Markdown stays under 1,500 tokens and includes clear system instructions for sports science analysis.

### Story 4.3: Spring AI Coaching Pipeline

- **Task 1:** Configure Spring AI ChatClient supporting profiles for local Ollama, Groq free tier, or OpenAI, falling back gracefully to Prompt Pack mode when no API key is provided.

- **Task 2:** Consume WorkoutAnalyzedEvent, generate the post-workout analysis, save it to MongoDB, and emit CoachReportReadyEvent to hevy.coach.report.ready.

**Definition of Done:** End-to-end module test verifies WorkoutAnalyzedEvent produces a stored report and emits CoachReportReadyEvent.

---

## Epic 5: Pluggable Messaging Hub & Telegram Adapter (`notification`)

Deliver workout analyses to the user's chat app and capture replies using an extensible multi-channel architecture.

### Story 5.1: Channel Port & Router Registry

- **Task 1:** Define NotificationChannelPort in notification.domain and implement NotificationRouterService that dispatches CoachReportReadyEvent and SystemAlertEvent payloads to all enabled channels for a user.

- **Task 2:** Add Redis rate-limiting per user and channel so burst events never trigger chat platform flood bans.

**Definition of Done:** Unit tests verify the router dynamically delegates to mock adapters registered for TELEGRAM and DISCORD.

### Story 5.2: Telegram Bot Outbound & Inbound Adapter

- **Task 1:** Implement TelegramNotificationAdapter using @HttpExchange against the Telegram Bot API to send MarkdownV2 formatted workout summaries with inline buttons.

- **Task 2:** Expose POST /api/webhooks/telegram to receive user text replies and publish InboundAthleteReplyEvent to hevy.athlete.reply.received.

**Definition of Done:** Replying to a Telegram workout summary message logs an AthleteContextDocument in MongoDB within two seconds.

### Story 5.3: Discord Webhook Adapter Skeleton (Extensibility Proof)

- **Task 1:** Create DiscordNotificationAdapter implements NotificationChannelPort enabled via @ConditionalOnProperty("barbellic.channels.discord.enabled") to format embeds for Discord webhooks.

**Definition of Done:** Toggling the property in application.yml routes workout summaries to Discord without touching a single line of code in coach or progression.

---

## Epic 6: Next.js App Router PWA (`frontend`)

Build the mobile-installable web interface for visualizing metrics, managing gym vendors, and chatting with the AI coach.

### Story 6.1: Native Auth Shell, HttpOnly Cookies & CSV Importer

- **Task 1:** Scaffold Next.js with TypeScript, Tailwind CSS, and a web manifest so the app installs as a Progressive Web App on Android and iOS.

- **Task 2:** Build native Barbellic registration and login screens using the identity module and secure HttpOnly session cookies; provide drag-and-drop CSV workout import for authenticated users. Hevy credentials and PRO API keys are managed separately in Settings → Connections.

**Definition of Done:** Unauthenticated users redirect to native Barbellic login, and valid sessions persist across browser restarts through the refresh flow.

### Story 6.2: Progression Charts & Multi-Vendor Gym Manager

- **Task 1:** Build the dashboard displaying volume trends, muscle group radar charts, body measurement graphs, and colored plateau badges (GAINING, PLATEAU, DECLINING).

- **Task 2:** Create the Multi-Vendor modal allowing users to define Gym A vs. Gym B equipment profiles and filter exercise charts by vendor.

**Definition of Done:** Switching vendor filters updates e1RM curves and PR badges instantaneously.

### Story 6.3: AI Coach Drawer, 1-Click Prompt Copy & Routine Sync Button

- **Task 1:** Build the workout detail drawer showing the AI analysis, a subjective note input box, and a Copy Prompt for ChatGPT/Claude/Gemini button.

- **Task 2:** Add an Apply Suggested Weights to Hevy Routine button that triggers the backend routine update endpoint.

**Definition of Done:** Clicking Copy Prompt copies the formatted Markdown pack to the clipboard with a toast confirmation.

---

## Epic 7: Observability, CI/CD & Senior Portfolio Polish

Package the project so engineering managers and open-source self-hosters see production-grade craftsmanship immediately.

### Story 7.1: Prometheus, Grafana & OpenTelemetry Observability

- **Task 1:** Add Prometheus and Grafana services with persistent volumes, healthchecks, and resource limits to `compose.yaml`.
- **Task 2:** Enable Spring Boot 4 OpenTelemetry tracing and create custom Micrometer timers for Hevy poll duration, Kafka consumer lag, and AI generation latency.
- **Task 3:** Export pre-configured Prometheus scrape configuration and Grafana dashboard JSON into the `infra` folder so it loads automatically on `docker compose up`.

**Definition of Done:** Distributed trace IDs propagate across HTTP requests, Kafka headers, and database queries, and Prometheus metrics render in Grafana dashboards.

### Story 7.2: GitHub Actions CI & CDS Multi-Arch Docker Builds

- **Task 1:** Create path-filtered GitHub Actions workflows running ./mvnw verify (executing JUnit 5, Modulith checks, and Testcontainers) and Next.js type-checking.

- **Task 2:** Write a multi-stage Dockerfile using eclipse-temurin:25-jre-alpine with Spring Boot 4 Class Data Sharing (CDS) and layered JARs.

**Definition of Done:** Backend container starts in under three seconds and publishes multi-arch images (linux/amd64, linux/arm64) to GitHub Container Registry.

### Story 7.3: ADR Documentation & Flagship README

- **Task 1:** Write four short Architecture Decision Records in docs/adr: 001-spring-modulith-over-microservices.md, 002-polyglot-persistence.md, 003-playwright-oauth-bypass.md, and 004-pluggable-notification-ports.md.

- **Task 2:** Assemble the root README.md featuring the auto-generated Spring Modulith C4 diagram, Grafana screenshots, PWA screenshots, and a 1-command self-hosting guide.

**Definition of Done:** Pin the repository to the 4th slot on your GitHub profile.
