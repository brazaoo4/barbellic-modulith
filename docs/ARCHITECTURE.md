### 1. System Overview

Barbellic is a self-hosted workout analytics, progression auto-regulation, and AI coaching platform built around Hevy. It uses an **Event-Driven Modular Monolith** architecture powered by **Java 25 LTS**, **Spring Boot 4.0**, and **Spring Modulith 2.1**, paired with a **Next.js App Router PWA** inside a single monorepo.

### 2. Spring Modulith Guide for First-Time Builders

A Modular Monolith gives you strict microservice isolation inside a single deployable JVM process. Spring Modulith enforces architectural boundaries at build time using four core rules:

- **Top-Level Package Modules:** Each domain subpackage of `com.barbellic` (`identity`, `ingestion`, `progression`, `coach`, and `notification`) is treated by Spring Modulith as an independent Application Module.
- **Visibility Encapsulation:** Only types placed directly in a module's root package (such as public DTOs or events) are visible to other modules; anything inside subpackages (`domain`, `internal`, `adapter`) is strictly private.
- **Package-Level Annotations:** Placing a **package-info.java** file annotated with `@ApplicationModule` and JSpecify `@NullMarked` at the root of each module enables compile-time null checks and boundary tracking.
- **Event-Driven Decoupling:** Modules never inject another module's services or repositories; instead, they publish records annotated with `@Externalized` to Apache Kafka using the Transactional Outbox pattern.
- **Automated Build Verification:** Calling `ApplicationModules.of(BarbellicApplication.class).verify()` inside a standard JUnit test fails your Maven build if any module illegally imports another module's internal classes.
- **Isolated Slice Testing:** Annotating an integration test with `@ApplicationModuleTest` boots only that single module's Spring beans and database repositories in milliseconds rather than the entire application.

### 3. Monorepo Directory Structure

To ensure GitHub classifies your repository as a **Java** project on your profile, place `frontend/** linguist-vendored` inside a root **.gitattributes** file.

### 3.1 Updated Monorepo Package Structure (Adding `identity`)

The `identity` module is the fifth Spring Modulith application module. It owns native Barbellic accounts and authentication; provider-specific integrations remain owned by their respective modules.

```perl
hevy-coach/
├── .gitattributes                         # Marks frontend as vendored so GitHub shows Java
├── compose.yaml                           # Kafka (KRaft), Postgres 16, Mongo 8, Redis 7, Grafana
├── ARCHITECTURE.md                        # System design & module contracts
├── BACKLOG.md                             # Agile epics, stories & tasks
├── docs/adr/                              # Architecture Decision Records (001-modulith.md, etc.)
├── frontend/                              # Next.js TypeScript PWA (opened separately in VS Code)
└── backend/                               # Spring Boot 4.0 + Java 25 (opened in IntelliJ IDEA)
    ├── pom.xml                            # Single backend pom.xml
    └── src/main/java/com/barbellic/
        ├── BarbellicApplication.java
        ├── shared/                        # Shared Kafka event records & common value objects
        ├── identity/                      # Module 0: Native Auth, Spring Security 7, JWT Cookies
        │   ├── package-info.java          # @ApplicationModule & @NullMarked
        │   ├── IdentityFacade.java        # Public API to validate user status
        │   ├── AuthenticatedUser.java     # Public authenticated-principal contract
        │   ├── CurrentUser.java           # Public @AuthenticationPrincipal meta-annotation
        │   ├── domain/                    # User entity, Role enum, RefreshToken model
        │   └── internal/                  # SecurityFilterChain, JwtCookieResolver, JPA repo
        ├── ingestion/                     # Module 1: Hevy OAuth2, Playwright, 30m Poller
        │   ├── package-info.java          # @ApplicationModule & @NullMarked
        │   ├── domain/                    # Sealed auth strategies & sync state models
        │   └── internal/                  # Playwright runner, @HttpExchange client, Redis repo
        ├── progression/                   # Module 2: e1RM math, Plateaus, Multi-Vendor Gyms
        │   ├── package-info.java
        │   ├── ProgressionFacade.java     # Public API exposed to REST controllers
        │   ├── domain/                    # Brzycki calculator, ACWR & vendor models
        │   └── internal/                  # JPA repositories, Kafka consumer, Redis cache
        ├── coach/                         # Module 3: Spring AI, Prompt Pack Exporter, Context
        │   ├── package-info.java
        │   ├── domain/                    # Prompt templates & athlete context models
        │   └── internal/                  # Mongo repositories, Spring AI client, Kafka consumer
        └── notification/                  # Module 4: Pluggable Messaging Hub (Telegram, Discord)
            ├── package-info.java
            ├── domain/                    # Channel-agnostic port interfaces
            └── internal/                  # Telegram adapter, future Discord adapter, router

```

### 4. Module Boundaries & Polyglot Persistence

Each module owns its dedicated storage engine inside the single JVM, enforced by scoping `@EnableJpaRepositories`, `@EnableMongoRepositories`, and `@EnableRedisRepositories` to specific module packages.

| **Module**       | **Primary Storage**       | **Messaging Role**  | **Core Responsibility**                                  |
| ---------------- | ------------------------- | ------------------- | --------------------------------------------------------- |
| **identity**     | PostgreSQL 16, Redis 7    | —                   | Native accounts, password hashes, JWT and refresh tokens |
| **ingestion**    | PostgreSQL 16, Redis 7    | Kafka Producer      | Hevy connections, Playwright OAuth2, token vault, poller  |
| **progression**  | PostgreSQL 16, Redis 7    | Consumer & Producer | e1RM math, multi-vendor gyms, routine push                |
| **coach**        | MongoDB 8                 | Consumer & Producer | Spring AI, provider preferences, prompt packs, notes      |
| **notification** | PostgreSQL 16, Redis 7    | Consumer & Producer | Channel connections, Telegram, future Discord/Slack      |

Because all modules run in one Spring Boot 4 process, you configure data sources cleanly in **application.yml** while keeping strict logical separation so modules never query another module's database.

### 4.1 Native Identity vs. External Connections Architecture

Users register and log into a native **Barbellic account** first. External services (Hevy, Telegram, Discord, and AI providers) are modeled as pluggable **Connections** linked to the user's native `UUID userId`. A Barbellic account can exist with zero external connections, and disconnecting a provider does not delete the user's account or historical workout data.

| **Domain Concept**         | **Owning Module** | **Storage**        | **Lifecycle & Behavior**                                                                                                                            |
| -------------------------- | ----------------- | ----------------- | --------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Native Account**         | `identity`        | PostgreSQL + Redis | Argon2id password hash, `ROLE_USER` / `ROLE_ADMIN`, JWT access tokens and rotating refresh tokens.                                                  |
| **Hevy Connection**        | `ingestion`       | PostgreSQL + Redis | Links a Hevy account to `userId`. Stores connection status (`CONNECTED`, `NEEDS_REAUTH`, `DISCONNECTED`) and auth type (`OAUTH_CREDENTIALS`, `PRO_API_KEY`, `CSV_ONLY`). |
| **Messaging Connections**  | `notification`    | PostgreSQL         | Links `userId` to Telegram (`chat_id` via deep-link handshake) or Discord (encrypted `webhook_url`).                                                |
| **AI Provider Connection** | `coach`           | MongoDB            | Stores per-user LLM preference (`OLLAMA`, `GROQ`, `OPENAI`, `PROMPT_PACK_ONLY`) and an AES-256 encrypted API key when required.                      |

The `identity` module is the source of truth for native user identity and account status. Other modules store only their own connection details and reference the account by `userId`; they do not read the `identity` module's repositories or tables directly. Public module interaction is through the identity module's root-package API (such as `IdentityFacade`) and authenticated principal contract.

### 4.2 Spring Security 7 & Stateless `HttpOnly` JWT Flow

1. **Registration & Login:** The user registers or logs into Barbellic via `/api/v1/auth/register` or `/api/v1/auth/login`. Passwords are hashed using **Argon2id** (`Argon2PasswordEncoder`). Public registration is controlled by `barbellic.auth.registration-enabled` and can be disabled by self-hosters.
2. **Cookie-Backed OAuth2 Resource Server:** Upon login, `identity` issues a short-lived signed JWT access token (15 minutes) and a long-lived opaque refresh token (30 days, stored in Redis with rotation detection) inside `HttpOnly`, `Secure`, `SameSite=Lax` cookies.
3. **Custom `BearerTokenResolver`:** Spring Security 7's OAuth2 Resource Server extracts the JWT directly from the `hc_access_token` cookie, populating the public `@CurrentUser` principal contract: `AuthenticatedUser(UUID userId, String email, Set<Role> roles)`. Keep `AuthenticatedUser` and the `@CurrentUser` annotation in the `identity` module's root package so other modules depend only on its public API.
4. **Tenant Isolation:** Every tenant-owned table and MongoDB document across `ingestion`, `progression`, `coach`, and `notification` is partitioned by `user_id`. Background pollers in `ingestion` only iterate over users whose `hevy_connections.connection_status = 'CONNECTED'`. All reads and writes must be scoped to the authenticated `userId`.
5. **Method-Level Authorization:** Enable method security with `@EnableMethodSecurity` and use role- and ownership-aware authorization (for example, `@PreAuthorize`) on application operations. A valid session must not grant access to another user's workouts, connections, or coaching data.

The refresh-token store tracks token families. Rotating a refresh token makes the previous token unusable; reuse of an already-rotated token invalidates the entire family. Cookie-based authentication must also be paired with an explicit CSRF strategy for state-changing browser requests.

### 4.3 Telegram Deep-Link Handshake Flow

Because Telegram does not know a user's Barbellic account email, linking Telegram uses a cryptographic deep-link handshake:

1. An authenticated user selects **Connect Telegram** in the Next.js PWA, which calls `POST /api/v1/connections/telegram/initiate`.
2. The backend generates a single-use random token with a 10-minute TTL in Redis (`tg:link:{token} -> userId`) and returns a bot deep-link URL in the form `https://t.me/YourBarbellicBot?start={token}`.
3. The user opens the link in Telegram, which sends `/start {token}` to the bot webhook.
4. The `notification` module resolves `tg:link:{token}` from Redis, pairs the user's `userId` with Telegram's `chat_id`, deletes the one-time token, persists the connection, and sends a confirmation message.


### 5. Event-Driven Kafka Topology

Modules interact asynchronously through five primary Kafka topics running in ZooKeeper-less KRaft mode:

| **Topic Name**                  | **Producer** | **Consumer** | **Payload Record**         | **Retry Policy**  |
| ------------------------------- | ------------ | ------------ | -------------------------- | ----------------- |
| **hevy.workouts.synced**        | ingestion    | progression  | `WorkoutSyncedEvent`       | 3 attempts to DLQ |
| **hevy.workouts.analyzed**      | progression  | coach        | `WorkoutAnalyzedEvent`     | 3 attempts to DLQ |
| **hevy.coach.report.ready**     | coach        | notification | `CoachReportReadyEvent`    | 3 attempts to DLQ |
| **hevy.athlete.reply.received** | notification | coach        | `InboundAthleteReplyEvent` | 3 attempts to DLQ |
| **hevy.system.alert**           | ingestion    | notification | `SystemAlertEvent`         | 3 attempts to DLQ |

Events are defined as immutable Java 25 `record` types inside the `shared` package and annotated with `@Externalized` so Spring Modulith guarantees delivery even if the broker briefly restarts. This includes `SystemAlertEvent` for integration states such as a Hevy connection requiring re-authentication.

### 6. Pluggable Multi-Channel Notification Architecture

To support **Telegram** initially while making **Discord**, Slack, or Matrix trivial to add later, the `notification` module uses the **Hexagonal Ports and Adapters (Strategy) Pattern**:

Java
```java
package com.barbellic.notification.domain;

public enum ChannelType { TELEGRAM, DISCORD, SLACK, WEB_PUSH }

public interface NotificationChannelPort {
    ChannelType supports();
    void sendWorkoutAnalysis(String userId, FormattedCoachMessage message);
    void sendSystemAlert(String userId, String alertText);
}

```

- **Outbound Routing:** A `NotificationRouterService` injects `List<NotificationChannelPort>`, maps each adapter by its `ChannelType`, and dispatches messages to every channel enabled in the user's preferences.
- **Inbound Normalization:** Webhook controllers in `notification.internal` (such as `TelegramWebhookController`) parse platform-specific JSON and publish a unified `InboundAthleteReplyEvent` to Kafka.
- **Zero-Touch Extensibility:** Adding Discord support later only requires creating `DiscordWebhookAdapter implements NotificationChannelPort` annotated with `@Component` and `@ConditionalOnProperty("barbellic.channels.discord.enabled")`.

### 7. Core Database Schemas

- **PostgreSQL 16 (progression module via Flyway):**
  - **equipment_vendors:** Stores id, user_id, gym_name, brand_name, and resistance_profile_multiplier.
  - **exercise_templates:** Stores id, hevy_template_id, title, primary_muscle, secondary_muscles, and vendor_id.
  - **workouts:** Stores id, hevy_workout_id (unique), user_id, title, started_at, ended_at, and total_volume_kg.
  - **workout_sets:** Stores id, workout_id, exercise_id, set_index, set_type, weight_kg, reps, rpe, duration_sec, and calculated_e1rm.
  - **exercise_progression_states:** Stores exercise_id, vendor_id, trend_status (`GAINING`, `PLATEAU`, `DECLINING`, `INSUFFICIENT`), acwr_ratio, and suggested_next_weight_kg.
- **MongoDB 8 (coach module):**
  - **athlete_context_logs:** Stores userId, createdAt, sourceChannel (`TELEGRAM`, `PWA`), rawText, extractedSleepHours, fatigueScore, and painLocations array.
  - **ai_coaching_reports:** Stores workoutId, userId, generatedAt, modelProvider (`OLLAMA`, `GROQ`, `OPENAI`, `NONE`), analysisMarkdown, and portablePromptPackMarkdown.
- **Redis 7 (ingestion & progression modules):**
  - **`auth:token:{userId}`:** Stores AES-256-GCM encrypted Hevy OAuth2 access and refresh tokens with TTL matching token expiry.
  - **sync:hash:{userId}:** Stores SHA-256 hash of the latest synced Hevy workout timestamp to prevent duplicate Kafka publications.
  - **cache:dashboard:{userId}:** Caches pre-aggregated dashboard chart payloads for five minutes, evicted whenever a new workout is analyzed.


### 7.1 Additional Database Schemas for Identity & Connections

- **PostgreSQL 16 (`identity` module):**
  - **app_users:** Stores `id` (UUID PK), `email` (unique), `display_name`, `password_hash` (Argon2id), `role` (`USER`, `ADMIN`), `created_at`, and `enabled`.
  - Refresh-token state is stored in Redis so rotation and token-family revocation can be handled without exposing raw refresh tokens in the database.
- **PostgreSQL 16 (`ingestion` module):**
  - **hevy_connections:** Stores `user_id` (UUID PK), `hevy_account_id`, `hevy_username`, `connection_type` (`OAUTH_CREDENTIALS`, `PRO_API_KEY`, `CSV_ONLY`), `connection_status` (`CONNECTED`, `NEEDS_REAUTH`, `DISCONNECTED`), `last_synced_at`, and `last_error_message`.
- **PostgreSQL 16 (`notification` module):**
  - **notification_connections:** Stores `id` (UUID PK), `user_id`, `channel_type` (`TELEGRAM`, `DISCORD`), `external_identifier` (Telegram `chat_id` or encrypted Discord webhook URL), `enabled`, and `linked_at`.
- **MongoDB 8 (`coach` module):**
  - **AI provider connection data:** Stores each user's preferred provider (`OLLAMA`, `GROQ`, `OPENAI`, `PROMPT_PACK_ONLY`) and an AES-256 encrypted API key where the provider requires one.
- **Redis 7 (`identity` and `notification` modules):**
  - **Refresh-token state:** Stores opaque refresh-token hashes, rotation state, and token-family identifiers for replay detection and family-wide revocation.
  - **`tg:link:{token}`:** Stores the one-time Telegram account-link token mapped to `userId`, with a 10-minute TTL.

The existing Redis keys in the core schema remain integration/progression state: `auth:token:{userId}` stores encrypted **Hevy provider** OAuth2 tokens, not the native Barbellic session cookies or refresh-token family state.
