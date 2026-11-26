# Barbellic Pre-Epic 6 Fixes, Hardening & Read API Field Guide

**Baseline:** `master` @ `2bf2e4f` (Epic 5 merged)  
**Target Stack:** Java 25 LTS · Spring Boot `4.2.0` · Spring Modulith `2.1.1` · Spring Security 7 · Jackson 3 (`tools.jackson.*`) · JSpecify (`@NullMarked` / `@Nullable`)  
**Scope:** Close verified backend bugs, expose read/chart/measurement APIs required by Epic 6 (Next.js PWA), harden security and operations, and reconcile documentation drift before writing any `frontend/` code.

---

## 0. Field Guide Overview & Ground-Truth Discrepancy Ledger

> [!IMPORTANT]
> Several claims in early pre-Epic 6 notes were drafted against `docs/PLAN_VS_ACTUAL.md` (captured at `dace0d4`) before Epic 5 Missions 6–7 merged into `master` (`2bf2e4f`), and without running the application context. Every finding below was verified directly against `backend/` source, migrations `V1`–`V6`, `pom.xml`, `application.yaml`, and a Spring Boot runtime `--debug` run.
>
> Note also that `docs/epic-5-notification-hub.md`, `docs/ARCHITECTURE.md`, and `docs/BACKLOG.md` do not exist in this working tree because `docs/` is currently gitignored at `.gitignore#L96`.

### Ground-Truth Discrepancy Table (Claims vs. `backend/` at `2bf2e4f`)

| Topic / Initial Assumption | Verified Reality in `backend/` | Remaining Action Needed |
|---|---|---|
| **1. `hevy.anomaly.feedback` consumer is missing** | **Already built & unit-tested.** `AnomalyFeedbackConsumer` consumes `hevy.anomaly.feedback` and calls `ProgressionDashboardService.resolveWorkoutExerciseAnomaly`, which updates `workout_sets`, persists `WorkoutAnomalyOverride`, recomputes `ExerciseProgressionState`, and deletes `cache:dashboard:{userId}`. Covered by `ProgressionDashboardServiceTest` (`L226–L331`). | **Fix 5 real bugs inside it** (Mission 1): (a) unused cross-module internal import `NotificationRouterService` in `ProgressionDashboardService.java#L4`; (b) missing `userId.equals(template.getUserId())` ownership check (`L171`); (c) pre-commit Redis cache eviction race (`L153, L202`); (d) working sets with `reps > 12` (`calculatedE1rm == null`) skip anomaly flagging (`WorkoutIngestionService.java#L131`, `ProgressionDashboardService.java#L129, L182`); (e) `workouts.total_volume_kg` is never updated when anomalies are detected or toggled. |
| **2. Story 5.3 `DiscordNotificationAdapter` is missing** | **Already built & unit-tested.** `DiscordNotificationAdapter` (`@ConditionalOnProperty("barbellic.channels.discord.enabled")`), `DiscordMessageFormatter`, `DiscordWebhookPayload`, and `DiscordNotificationAdapterTest` exist. `NotificationRouterService.java#L82–L84` already decrypts Discord webhook URLs via `AesGcmSecretEncryptor`. | **Harden 3 gaps** (Mission 3): (a) add defense-in-depth URL allowlist check at outbound `postWebhook(...)` send time; (b) enforce Discord's 6,000-character combined embed limit in `DiscordMessageFormatter`; (c) configure explicit connect/read HTTP timeouts on `RestClient`. |
| **3. Dashboard has an N+1 lazy `w.getSets()` query** | **False alarm on lazy N+1.** `WorkoutRepository.findByUserIdAndStartedAtGreaterThanEqualOrderByStartedAtDesc` (`WorkoutRepository.java#L16–L17`) already has `@EntityGraph(attributePaths = "sets")`. | **Fix duplicate hydration instead** (Mission 5): `ProgressionDashboardService.getDashboard` invokes that `@EntityGraph` query *twice* on every cache miss — once for 30d workouts (`L71–L72`) and once inside `ProgressionAnalyzer.computeAcwr` for 28d loads (`L153–L154`). Replace both with lightweight projections. |
| **4. `AesGcmSecretEncryptor` & 32-byte key check are missing** | **Partially built.** `com.barbellic.shared.crypto.AesGcmSecretEncryptor` exists (used by `coach` and `notification`) and already enforces 32-byte keys in its constructor. `ingestion` still maintains a duplicate `AesGcmTokenEncryptor` (`ingestion/internal/security/AesGcmTokenEncryptor.java`) that also checks 32 bytes. | **Unify & fail fast** (Mission 6): delete `AesGcmTokenEncryptor`, migrate `HevyTokenService` & `HevySyncService` to `AesGcmSecretEncryptor`, strip hardcoded dev secrets from `application.yaml`, and fail cleanly on blank/unexpanded key placeholders. |
| **5. Resilience4j may not fire on Spring Boot `4.2.0`** | **Verified active at runtime.** Running `BarbellicApplicationTests` with `-Ddebug` confirmed `AopAutoConfiguration` (`CglibAutoProxyConfiguration`), `CircuitBreakerAutoConfiguration` (`circuitBreakerAspect` + metrics), and `RateLimiterAutoConfiguration` (`rateLimiterAspect` + metrics) all match and register aspect beans. | **Fix 2 real caveats** (Missions 2 & 7): (a) `CoachPipelineService.java#L110–L124` does **not** catch `CallNotPermittedException` when `llmApi` opens, sending reports to Kafka retries/DLT instead of `PROMPT_PACK_ONLY` fallback; (b) Boot 4 relocated `HealthIndicator`, so `CircuitBreakersHealthIndicatorAutoConfiguration` & `RateLimitersHealthIndicatorAutoConfiguration` silently skip; (c) `ResilientHevyClient.hevyFallback` returns an empty list, letting `HevySyncService` advance `lastSyncedAt` past missed workouts. |
| **6. Historical backfill, Read APIs, CSRF, Poller, Docs** | **100% valid gaps.** `VolumeTrendSummary` buckets by `generatedAt`; no workout list/detail, exercise time series, weekly volume, or body measurement endpoints exist; CSRF is disabled; `JitteredWorkoutPoller` calls `TimeUnit.SECONDS.sleep(...)`; `AuthController` emits plain-text errors; `docs/` is gitignored. | **Plus 2 bonus findings** (Missions 5 & 7): (a) `GET /api/v1/connections/hevy/status` returns only `{ status }` and omits `authType`, `lastSyncedAt`, and `errorMessage` needed by Epic 6; (b) `docs/DESIGN_HANDOFF.md` §4.3 & §8 cite wrong Discord path `…/notifications/discord` (actual: `PUT /api/v1/connections/discord`); (c) `backend/mvnw` lacks `+x` executable bit in git. |

### Module Boundary & Dependency Map

```mermaid
flowchart LR
    SH["shared (OPEN)\ncrypto · shared.event · shared.web"]
    ID["identity\nSecurityConfig · AuthController · @CurrentUser"]
    IN["ingestion\nHevyClient · Poller · ConnectionController"]
    PR["progression\nIngestion · Math · Dashboard · Read APIs"]
    CO["coach\nPipeline · VolumeTrend · PromptPack · Admin"]
    NO["notification\nRouter · Telegram · Discord · Webhook"]

    ID --> SH
    IN -->|WorkoutSyncedEvent, SystemAlertEvent| PR
    IN -->|SystemAlertEvent| NO
    IN --> SH
    PR -->|WorkoutAnalyzedEvent| CO
    PR --> ID
    PR --> SH
    CO -->|CoachReportReadyEvent| NO
    CO --> ID
    CO --> SH
    NO -->|AnomalyFeedbackEvent| PR
    NO -->|InboundAthleteReplyEvent| CO
    NO --> ID
    NO --> SH
```

> [!WARNING]
> Spring Modulith (`2.1.1`) enforces strict package encapsulation. No module may import `..internal..` classes from another module. Mission 1's first fix is deleting the stray `import com.barbellic.notification.internal.service.NotificationRouterService;` at `ProgressionDashboardService.java#L4`. Run `sh ./mvnw -q test -Dtest=ModularityTests` after **every** mission.

### Global Engineering Conventions (Non-Negotiable)

- **DTOs & Events:** Java 25 `record`s; JSpecify `@NullMarked` package-info + `@Nullable` on nullable fields/params; Jackson 3 (`tools.jackson.*`) where programmatic mapping is used. (Note: existing DTOs/clients still use `com.fasterxml.jackson.annotation.*` annotations supported by Jackson 3 compatibility; keep `tools.jackson.databind.ObjectMapper` for mapper injections.)
- **JPA Entities:** Plain classes with protected no-arg constructor, explicit getters/setters, `@PrePersist` / `@PreUpdate` lifecycle hooks — **never Lombok**.
- **Migrations:** Global Flyway sequence in `backend/src/main/resources/db/migration/` (`V1`–`V6` exist; next is `V7__...`). Never edit applied migrations.
- **Tenant Isolation:** Every authenticated endpoint resolves `@CurrentUser AuthenticatedUser user`, scopes queries by `user.userId()`, and returns **`404 Not Found`** (never `403`) on missing or cross-tenant IDs.

---

## Part 1: Close Remaining Domain Bugs & Hardening Loops

---

### Mission 1 — Harden Anomaly Feedback Loop & Outlier/ACWR Volume Math (`progression`)

**Goal:** Eliminate cross-tenant/cache-race/Modulith-import bugs in the existing anomaly feedback flow, align outlier scope documentation with equipment-agnostic behavior, and exclude anomalous working sets from workout volume & ACWR so a 2:1 cable pulley never causes false `CAUTION` or `DANGER` load spikes.

#### Verified Codebase Traps
1. **Cross-module `internal` import (`ProgressionDashboardService.java#L4`):** Imports `com.barbellic.notification.internal.service.NotificationRouterService` (unused). This is a latent Spring Modulith violation waiting to fail if referenced or tightened.
2. **Incomplete template ownership check (`ProgressionDashboardService.java#L171–L178`):** `resolveWorkoutExerciseAnomaly` checks `userId.equals(workout.getUserId())`, then looks up `templateRepository.findById(exerciseId)` without verifying `userId.equals(template.getUserId())` or confirming that `exerciseId` actually exists in `workout.getSets()`.
3. **Pre-commit Redis cache eviction (`ProgressionDashboardService.java#L153, L202`):** Both `toggleSetAnomaly` and `resolveWorkoutExerciseAnomaly` call `redisTemplate.delete("cache:dashboard:" + userId)` *inside* the `@Transactional` method before PostgreSQL commits. A concurrent `GET /dashboard` during that window can cache stale pre-toggle data for 5 minutes. Compare with `WorkoutIngestionService.java#L171–L180`, which already uses `afterCommit()`.
4. **High-rep working sets escape anomaly flags (`WorkoutIngestionService.java#L131`, `ProgressionDashboardService.java#L129, L182`):** Flagging loops currently check `ws.getSetType() != SetType.WARMUP && ws.getCalculatedE1rm() != null`. Since `StrengthMath.brzyckiE1rm` returns empty for `reps > 12` (`StrengthMath.java#L10, L17`), a 15-rep cable set on a 2:1 pulley has `calculatedE1rm == null` and remains `is_anomaly = false` even when the exercise's top 8–12 rep set triggered an outlier alert.
5. **Anomalous sets inflate `workouts.total_volume_kg` and ACWR (`WorkoutIngestionService.java#L98–L100`, `ProgressionAnalyzer.java#L146–L163`):** `totalVolume` is summed during ingestion *before* `plateauAnalyzer.assessSession(...)` runs, and neither `toggleSetAnomaly` nor `resolveWorkoutExerciseAnomaly` recalculates `workout.setTotalVolumeKg(...)`. Consequently, `ProgressionAnalyzer.computeAcwr(userId)` counts 2:1 pulley weight spikes in `acuteLoad` / `chronicWeeklyLoad`.
6. **Equipment-agnostic reality (`PlateauAnalyzer.java#L43–L85`):** Neither `HevyProWorkoutsResponse`, `HevyWebWorkoutsResponse`, `WorkoutSyncedEvent`, nor `exercise_templates` (`V5__init_progression_schema.sql#L3–L10`) stores equipment type. `PlateauAnalyzer` (`MIN_BASELINE_SESSIONS = 4`, `OUTLIER_THRESHOLD_PCT = 25.0`) runs on **all** exercises with ≥4 clean prior sessions — not just machine/cable movements.

#### Flow & Design

```mermaid
sequenceDiagram
    autonumber
    participant Kafka as hevy.anomaly.feedback / REST PATCH
    participant Ctl as AnomalyFeedbackConsumer / ProgressionController
    participant Svc as ProgressionDashboardService
    participant DB as Postgres (sets, workouts, overrides, states)
    participant Redis as Redis (cache:dashboard:*)

    Kafka->>Ctl: Event or PATCH { anomaly }
    Ctl->>Svc: resolveWorkoutExerciseAnomaly / toggleSetAnomaly
    Svc->>DB: Load Workout + ExerciseTemplate (verify userId on both + exercise in workout)
    alt Missing or cross-tenant
        Svc-->>Ctl: Kafka: log & return (no DLT poison) / REST: 404 Not Found
    else Valid & owned
        Svc->>DB: Update is_anomaly on ALL non-WARMUP sets for exerciseId
        Svc->>DB: Recompute workout.totalVolumeKg excluding is_anomaly=true & WARMUP
        Svc->>DB: Upsert WorkoutAnomalyOverride (CONFIRMED_REAL | CONFIRMED_ANOMALY)
        Svc->>DB: ProgressionAnalyzer.recomputeExercise(...)
        Svc->>Redis: Register afterCommit -> delete cache:dashboard:{userId}
    end
```

#### Implementation Contract & Refactor Checklist

- **Target files:**
  - `backend/src/main/java/com/barbellic/progression/internal/service/ProgressionDashboardService.java`
  - `backend/src/main/java/com/barbellic/progression/internal/service/WorkoutIngestionService.java`
  - `backend/src/main/java/com/barbellic/progression/internal/service/PlateauAnalyzer.java` (audit confirmation + Javadoc/comment alignment)
  - `backend/src/test/java/com/barbellic/progression/WorkoutIngestionServiceTest.java`
  - `backend/src/test/java/com/barbellic/progression/ProgressionDashboardServiceTest.java`
- **Shared Mutation Helper:** Extract one private transactional helper `applyWorkoutExerciseAnomaly(Workout workout, UUID userId, UUID exerciseId, boolean confirmedAnomaly)` shared by `toggleSetAnomaly` and `resolveWorkoutExerciseAnomaly`.
- **Volume Calculation Rule (Single Source of Truth):** Define one shared package-private or static helper (e.g., on `Workout` or `WorkoutVolumeCalculator`) used by both `WorkoutIngestionService` and `ProgressionDashboardService`:
  - Include a `WorkoutSet` in `workout.totalVolumeKg` **iff** `set.getSetType() != SetType.WARMUP && !set.isAnomaly() && set.getWeightKg() != null && set.getReps() != null`.
  - In `WorkoutIngestionService.upsert`, compute `totalVolume` **after** the `plateauAnalyzer.assessSession` outlier loop finishes marking sets.
- **Flagging Condition:** Replace `ws.getSetType() != SetType.WARMUP && ws.getCalculatedE1rm() != null` with `ws.getSetType() != SetType.WARMUP` in `WorkoutIngestionService.upsert` and `ProgressionDashboardService` when applying exercise-level anomaly flags. (Triggering detection still uses top `NORMAL`/`FAILURE` set with valid e1RM.)
- **Product Copy Alignment:** Keep `PlateauAnalyzer` equipment-agnostic (catches machine/cable pulley swaps **and** accidental lb-vs-kg or plate-math typos). Update `DESIGN_HANDOFF.md` §4.5 wording accordingly so UI copy never falsely promises "machine/cable only."

<details>
<summary>Implementation hints (after-commit eviction & existing test impact)</summary>

1. Wrap `redisTemplate.delete("cache:dashboard:" + userId)` in a private `evictDashboardCacheAfterCommit(UUID userId)` helper checking `TransactionSynchronizationManager.isSynchronizationActive()`, matching `WorkoutIngestionService.java#L171–L180` so unit tests without active Spring transactions still execute the delete immediately.
2. In `WorkoutIngestionServiceTest.java#L199`, the existing test `upsert_outlierDetected_shouldFlagWorkingSetsAndEmitOneAnomalyFlag` currently asserts `930.0` volume on a workout whose **only** exercise is anomalous. Update that assertion to `0.00` (since all working sets were flagged anomalous) and add a mixed-exercise test proving non-anomalous exercises still contribute to `totalVolumeKg` while the anomalous exercise contributes `0`.
3. In `ProgressionDashboardServiceTest.java#L244–L247`, `warmupSet` must continue to remain unchanged when `confirmedAnomaly=false` (confirming warmup sets stay untouched, or note that warmups never get flagged `true` during ingestion).
4. Add unit test coverage in `ProgressionDashboardServiceTest` for: cross-tenant `template.getUserId()`, `exerciseId` absent from `workout`, `reps > 12` working set toggling (`calculatedE1rm == null`), and `workout.getTotalVolumeKg()` recalculation in both directions (`true -> false` restores volume; `false -> true` subtracts volume).

</details>

#### Verification Checklist
- [ ] `sh ./mvnw -q test -Dtest=ModularityTests,WorkoutIngestionServiceTest,ProgressionDashboardServiceTest,PlateauAnalyzerTest,AcwrResultTest` passes.
- [ ] Grep confirms `NotificationRouterService` import is gone from `progression/`.
- [ ] `WorkoutIngestionService` and `ProgressionDashboardService` share the exact same working-volume predicate (`!isAnomaly && setType != WARMUP`).

---

### Mission 2 — Fix Historical Backfill & Prompt-Pack Refresh Volume Bug + Open-Breaker Fallback (`progression` → `coach`)

**Goal:** Bucket 7-day and 28-day coaching volume trends by actual `workoutStartedAt` instead of report creation time (`generatedAt`), preserve that anchor when refreshing prompt packs, and prevent an open `llmApi` circuit breaker from crashing the Kafka consumer into DLT.

#### Verified Codebase Traps
1. **Backfill pile-up (`VolumeTrendSummary.java#L37`, `CoachPipelineService.java#L91–L98`):** During initial sync (`HevySyncService` pulls up to 100 recent workouts in one run), every workout's `AiCoachingReportDocument` gets `generatedAt ≈ now`. `VolumeTrendSummary.fromRecentReports` checks `!prior.generatedAt().isBefore(sevenDaysAgo)`, so 3 months of synced workouts pile into `last7DaysVolumeKg`.
2. **Prompt-pack refresh shifts historical window (`CoachPipelineService.java#L191–L198`):** Calling `GET /api/v1/coach/workouts/{workoutId}/prompt-pack` after a new athlete note recalculates `volumeTrend` using `now` instead of the workout's date and updates `generatedAt` (`AiCoachingReportDocument.java#L148`).
3. **Same-day/out-of-order replay leak:** Queries ordered by `generatedAt` can include workouts chronologically *after* a historical workout being re-analyzed, distorting that workout's point-in-time 28-day load.
4. **Open circuit breaker crashes Kafka consumer (`CoachPipelineService.java#L110–L124`):** `SpringAiCoachingAdapter.generateCoachingAnalysis` is annotated with `@CircuitBreaker(name = "llmApi")`. When the breaker opens, Resilience4j throws `io.github.resilience4j.circuitbreaker.CallNotPermittedException` (a `RuntimeException`, **not** `LlmInvocationException`). `CoachPipelineService` only catches `LlmInvocationException` and `SecretEncryptionException`, causing `WorkoutAnalyzedConsumer` to retry 3 times and drop the report to `hevy.workouts.analyzed.dlt` instead of degrading to `PROMPT_PACK_ONLY`.

#### Backfill Bug vs. Fixed Bucketing Flow

```mermaid
flowchart LR
    subgraph Before["Current Bug (generatedAt)"]
        B1["Hevy Backfill: 40 workouts\n(Mar–Jun)"] --> B2["All analyzed at T0\ngeneratedAt = T0"]
        B2 --> B3["Every prior.generatedAt >= T0 - 7d"]
        B3 --> B4["last7DaysVolumeKg = 4-month sum!"]
    end

    subgraph After["Fixed (workoutStartedAt)"]
        A1["WorkoutAnalyzedEvent\n+ workoutStartedAt"] --> A2["AiCoachingReportDocument\n+ workoutStartedAt (nullable for legacy)"]
        A2 --> A3["Anchor = workoutStartedAt\nWindow: [anchor-28d, anchor]"]
        A3 --> A4["7d bucket: [anchor-7d, anchor]\nPreserved across prompt-pack refresh"]
    end
```

#### Event, Document & Service Contracts

1. **`WorkoutAnalyzedEvent` (`com.barbellic.progression.event.WorkoutAnalyzedEvent`):**
   - Add `Instant workoutStartedAt` field (populate from `workout.getStartedAt()` in `ProgressionAnalyzer.recomputeAndPublish`).
   - **Kafka Deserialization Trap:** Local dev containers holding unconsumed pre-change `WorkoutAnalyzedEvent` messages lacking `workoutStartedAt` would deserialize `workoutStartedAt = null`. Annotate `@Nullable Instant workoutStartedAt` during rollout or guard with `event.workoutStartedAt() != null ? event.workoutStartedAt() : Instant.now(clock)` in `CoachPipelineService` (or reset local Kafka topics during dev deployment).
2. **`AiCoachingReportDocument` (`com.barbellic.coach.internal.domain.AiCoachingReportDocument`):**
   - Add `@Nullable Instant workoutStartedAt` field (nullable so legacy MongoDB documents missing the field deserialize cleanly without migration).
   - Add `@CompoundIndex(name = "idx_report_user_workout_started", def = "{'userId': 1, 'workoutStartedAt': -1}")` (`spring.data.mongodb.auto-index-creation` is `true` in `application.yaml#L30`).
   - Add helper `public Instant effectiveWorkoutStartedAt()` returning `workoutStartedAt != null ? workoutStartedAt : generatedAt`.
   - Update `createOrReplace(...)` to accept and truncate `workoutStartedAt` (`truncatedTo(ChronoUnit.MILLIS)`), and keep `workoutStartedAt` **unchanged** in `withRefreshedPromptPack(...)`.
3. **`AiCoachingReportRepository`:**
   - Replace `generatedAt`-window reliance with a query fetching user reports whose effective workout timestamp falls in `[trendCutoff, anchor]`:
     ```java
     @Query("{ 'userId': ?0, '$or': [ "
          + "{ 'workoutStartedAt': { '$gte': ?1, '$lte': ?2 } }, "
          + "{ 'workoutStartedAt': null, 'generatedAt': { '$gte': ?1, '$lte': ?2 } } "
          + "] }")
     List<AiCoachingReportDocument> findReportsForVolumeWindow(UUID userId, Instant from, Instant to);
     ```
4. **`VolumeTrendSummary` (`com.barbellic.coach.internal.service.VolumeTrendSummary`):**
   - Keep `referenceTime` anchored to `anchor = workoutStartedAt`.
   - For each `prior` report (excluding `currentWorkoutId`): inspect `Instant priorTime = prior.effectiveWorkoutStartedAt()`. Ignore entries outside `[anchor - 28d, anchor]`; add to `total28d`; add to `total7d` only if `!priorTime.isBefore(anchor.minus(7, ChronoUnit.DAYS)) && !priorTime.isAfter(anchor)`.
5. **`CoachPipelineService` (`com.barbellic.coach.internal.service.CoachPipelineService`):**
   - In `processWorkoutAnalyzed`: anchor `trendCutoff` and `VolumeTrendSummary` on `workoutStartedAt` (truncating to millis), while keeping `now` for `generatedAt` and note context lookup.
   - Catch `io.github.resilience4j.circuitbreaker.CallNotPermittedException` alongside `LlmInvocationException` in `processWorkoutAnalyzed` and degrade to `PROMPT_PACK_ONLY` (`fallbackUsed = true`, `fallbackReason = "LLM circuit breaker is open"`).
   - In `getPromptPack`: anchor `trendCutoff` and `VolumeTrendSummary` on `report.effectiveWorkoutStartedAt()`, not `now`.

<details>
<summary>Implementation hints (PromptPackGenerator & test updates)</summary>

1. In `PromptPackGenerator.buildUserPrompt(...)`, consider labeling the date line with `workoutStartedAt` (or passing `workoutStartedAt` alongside `generatedAt`) so historical prompt packs don't claim an old workout occurred "Analyzed: today".
2. Existing callers in `CoachPipelineServiceTest` (`sampleEvent()`) and `CoachControllerIntegrationTest` (`L108–L114`) invoke `WorkoutAnalyzedEvent` and `AiCoachingReportDocument.createOrReplace` constructors directly — update those call sites and add:
   - `VolumeTrendSummaryTest`: backfilled reports spread across days `-25`, `-15`, `-9`, `-3`, `0` all sharing `generatedAt = now` -> verify `last7DaysVolumeKg` includes only days `-3` and `0`, and `workoutStartedAt == null` legacy fallback uses `generatedAt`.
   - `CoachPipelineServiceTest`: test that `CallNotPermittedException` triggers `PROMPT_PACK_ONLY` fallback (`fallbackUsed = true`) instead of propagating, and test that `getPromptPack` preserves historical volume window on refresh.

</details>

#### Verification Checklist
- [ ] `sh ./mvnw -q test -Dtest=ModularityTests,CoachPipelineServiceTest,VolumeTrendSummaryTest,PromptPackGeneratorTest,CoachControllerIntegrationTest` passes.
- [ ] Reprocessing 30 days of historical workouts in chronological or reverse-chronological order produces accurate 7-day vs. 28-day volume splits.
- [ ] Refreshing a 14-day-old workout's prompt pack does not pull older workouts into `last7DaysVolumeKg`.

---

### Mission 3 — Harden Existing `DiscordNotificationAdapter` & `DiscordMessageFormatter` (`notification`)

**Goal:** Harden the already-implemented Discord outbound adapter with defense-in-depth webhook URL validation at send time, combined 6,000-char embed budget enforcement, and explicit HTTP client timeouts — without modifying `NotificationRouterService`, `coach`, or `progression`.

#### Verified Current State & Gaps
- `DiscordNotificationAdapter` (`@ConditionalOnProperty(prefix = "barbellic.channels.discord", name = "enabled", havingValue = "true")`), `DiscordMessageFormatter`, and `DiscordWebhookPayload` already exist and pass `DiscordNotificationAdapterTest`.
- `NotificationRouterService.java#L82–L84` already decrypts `ChannelType.DISCORD` destinations via `AesGcmSecretEncryptor` before calling `port.sendWorkoutAnalysis(dest, message)` / `port.sendSystemAlert(dest, ...)`.
- **Remaining Hardening Gaps:**
  1. **No defense-in-depth URL validation in `DiscordNotificationAdapter.postWebhook`:** Currently only checks `destination == null || destination.isBlank()` (`DiscordNotificationAdapter.java#L50`). If a tampered or legacy DB row bypasses controller validation, `RestClient` could make an arbitrary outbound SSRF request.
  2. **Missing combined 6,000-char Discord embed limit in `DiscordMessageFormatter`:** Discord rejects webhooks whose sum of `title + description + fields[].name + fields[].value` exceeds **6,000 characters**, even when each individual field obeys `256` / `4096` / `1024`. Currently a 4,096-char description + two 1,024-char fields = ~6,160 chars → HTTP 400 from Discord.
  3. **No explicit HTTP timeouts:** `RestClient.builder().build()` in `DiscordNotificationAdapter.java#L21` (and `TelegramClientConfig.java#L21`) uses default `HttpClient` timeouts, risking stalled virtual/platform threads on hung upstream endpoints.

#### Implementation Contract & Hardening Checklist

- **Target files (all inside `com.barbellic.notification.internal`):**
  - New shared package-internal validator: `com.barbellic.notification.internal.domain.DiscordWebhookValidator` (or `service` / `adapter`)
  - `NotificationConnectionService.java` (reuse `DiscordWebhookValidator` instead of duplicating regex)
  - `DiscordNotificationAdapter.java`
  - `DiscordMessageFormatter.java`
  - `DiscordNotificationAdapterTest.java`
  - `TelegramClientConfig.java` (apply matching connect/read timeouts for consistency)
- **Defense-in-Depth URL Validation:**
  - Move `DISCORD_WEBHOOK_PATTERN` (`^https://(?:discord|discordapp)\\.com/api/webhooks/\\d{17,22}/[A-Za-z0-9_-]{40,120}/?$`) into `DiscordWebhookValidator.validateAndNormalize(String url)`.
  - Enforce in `DiscordNotificationAdapter.postWebhook` via an injected `Predicate<String>` validator (defaulting to `DiscordWebhookValidator::isValid` in the `@Autowired`/public no-arg constructor, and overridable via a package-private test factory `withRestClientAndValidator(RestClient, Predicate<String>)` so `DiscordNotificationAdapterTest`'s localhost `HttpServer` still works).
- **Combined 6,000-Char Embed Budget:**
  - Add `static final int MAX_EMBED_TOTAL_CHARS = 6000;` in `DiscordMessageFormatter`.
  - Compute field character budget first, then clamp `description` to `Math.min(MAX_DESCRIPTION_LENGTH, MAX_EMBED_TOTAL_CHARS - title.length() - fieldsTotalChars)` (preserving `"..."` suffix on truncation).
- **Explicit HTTP Timeouts:**
  - Configure `JdkClientHttpRequestFactory` (`java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()` with `setReadTimeout(Duration.ofSeconds(10))`) on `DiscordNotificationAdapter`'s `RestClient`.

<details>
<summary>Implementation hints (testing SSRF rejection & 6,000-char clamping)</summary>

1. Keep `DiscordNotificationAdapter()` public/package-private no-arg constructor as the Spring bean constructor (or single-constructor injection using default `RestClient` with timeouts + strict `DiscordWebhookValidator::isValid`), so `ApplicationContextRunner` tests in `DiscordNotificationAdapterTest` keep passing with zero mock setup.
2. Add two new tests in `DiscordNotificationAdapterTest`:
   - `postWebhook` with default validator rejects `http://127.0.0.1:...` and `https://evil.com/...` with `IllegalArgumentException` before opening any socket.
   - `formatWorkoutAnalysis` with 4,096+ char description and large summary/anomalies produces an embed whose total characters across `title + description + fields` is `<= 6000`.

</details>

#### Verification Checklist
- [ ] `sh ./mvnw -q test -Dtest=ModularityTests,DiscordNotificationAdapterTest,NotificationConnectionServiceTest,NotificationConnectionControllerIntegrationTest,NotificationRouterServiceTest` passes.
- [ ] `NotificationRouterService`, `coach`, and `progression` require **zero** edits.

---

## Part 2: Build Missing Read & Body-Measurement APIs for Epic 6 (Next.js PWA)

---

### Mission 4 — Workout History, Workout Detail & Exercise-Level Anomaly Toggle (`progression`)

**Goal:** Expose paginated workout history (filterable by anomaly state), full workout detail grouped by exercise with sets and overrides, and a clean exercise-in-workout anomaly toggle endpoint aligned with `workout_anomaly_overrides`.

#### Verified Codebase Traps
1. **`@EntityGraph` + `Pageable` pagination trap (`HHH90003004`):** Never pair `@EntityGraph(attributePaths = "sets")` with Spring Data `Pageable` — Hibernate logs `firstResult/maxResults specified with collection fetch; applying in memory` and loads every workout in the user's history into RAM. Query paginated summary projections first (aggregate `COUNT` / `BOOL_OR`), never hydrating the `sets` collection on the list endpoint.
2. **Duplicate `exerciseId` in one workout:** An athlete can perform the same exercise twice in one session (e.g., at `exerciseIndex = 0` and later as a finisher at `exerciseIndex = 4`), because `workout_sets` has `UNIQUE (workout_id, exercise_index, set_index)` (`V5__init_progression_schema.sql#L39`). Grouping detail sets by `exerciseId` alone collapses distinct blocks; group by `(exerciseIndex, exerciseId)` ordered by `exerciseIndex ASC, setIndex ASC`.
3. **Cross-tenant leakage:** Cross-tenant `GET /workouts/{workoutId}` or `PATCH /workouts/{workoutId}/exercises/{exerciseId}/anomaly` must return `404 Not Found` (use `workoutRepository.findByIdAndUserId(workoutId, userId)`), never `403`.
4. **Optional V7 Read Index (`V7__progression_read_indexes.sql`):** `V5` already has `idx_workouts_user_started ON workouts(user_id, started_at DESC)` and `idx_set_exercise_workout ON workout_sets(exercise_id, workout_id)`. Add a partial index for fast `hasAnomalies=true` lookups:
   ```sql
   CREATE INDEX idx_workout_sets_workout_anomaly
       ON workout_sets(workout_id)
       WHERE is_anomaly = TRUE;
   ```

#### API & DTO Contracts (`com.barbellic.progression.internal.dto`)

##### 1. `GET /api/v1/progression/workouts`
- **Query params:**
  - `page` (default `0`, clamped `>= 0`)
  - `size` (default `20`, clamped `1..50`)
  - `hasAnomalies` (optional `Boolean`: `null` = all, `true` = only workouts with ≥1 anomalous set, `false` = only clean workouts)
- **Response (`200 OK`):** `WorkoutListPageResponse`
  ```java
  public record WorkoutListPageResponse(
      List<WorkoutSummaryItem> items,
      int page,
      int size,
      long totalElements,
      int totalPages,
      boolean hasNext
  ) {
      public record WorkoutSummaryItem(
          UUID workoutId,
          String title,
          Instant startedAt,
          @Nullable Instant endedAt,
          double totalVolumeKg,
          int totalSets,
          int exerciseCount,
          boolean hasAnomalies
      ) {}
  }
  ```

##### 2. `GET /api/v1/progression/workouts/{workoutId}`
- **Response (`200 OK`, or `404 Not Found` if missing / wrong `userId`):** `WorkoutDetailResponse`
  ```java
  public record WorkoutDetailResponse(
      UUID workoutId,
      String hevyWorkoutId,
      String title,
      Instant startedAt,
      @Nullable Instant endedAt,
      double totalVolumeKg,
      boolean hasAnomalies,
      List<WorkoutExerciseDetail> exercises
  ) {
      public record WorkoutExerciseDetail(
          UUID exerciseId,
          String exerciseTitle,
          int exerciseIndex,
          boolean hasAnomalies,
          @Nullable AnomalyResolution overrideResolution,
          List<WorkoutSetDetail> sets
      ) {}

      public record WorkoutSetDetail(
          UUID setId,
          UUID exerciseId,
          String exerciseTitle,
          int exerciseIndex,
          int setIndex,
          SetType setType,
          @Nullable Double weightKg,
          @Nullable Integer reps,
          @Nullable Double rpe,
          @Nullable Integer durationSec,
          @Nullable Double distanceMeters,
          @Nullable Double calculatedE1rm,
          boolean isAnomaly
      ) {}
  }
  ```

##### 3. `PATCH /api/v1/progression/workouts/{workoutId}/exercises/{exerciseId}/anomaly`
- **Request Body:** existing `ProgressionController.ToggleAnomalyRequest(boolean anomaly)`
- **Response:** `204 No Content` (`404 Not Found` if `workoutId` not owned by caller, `exerciseId` not owned by caller, or `exerciseId` has no sets in `workoutId`).
- **Behavior:** Delegates to the same Mission 1 core mutation helper as `PATCH /api/v1/progression/sets/{setId}/anomaly` (keep the `/sets/{setId}/anomaly` route intact for backward compatibility so existing clients/tests never break). Updates all non-`WARMUP` sets of `exerciseId` in the workout, recomputes `workout.totalVolumeKg`, saves `WorkoutAnomalyOverride` (`CONFIRMED_ANOMALY` / `CONFIRMED_REAL`), recomputes `ExerciseProgressionState`, and evicts `cache:dashboard:{userId}` `afterCommit`.

<details>
<summary>Implementation hints (native pagination query & detail hydration)</summary>

1. For `GET /workouts`, use a native SQL query on `workouts w` with a `LEFT JOIN` aggregate or `EXISTS`/`SUM(CASE WHEN ws.is_anomaly THEN 1 ELSE 0 END)` + `COUNT(ws.id)` + `COUNT(DISTINCT ws.exercise_id)` paired with a matching `countQuery` (since `hasAnomalies` filters on aggregated set state, filtering via `EXISTS (SELECT 1 FROM workout_sets s WHERE s.workout_id = w.id AND s.is_anomaly = TRUE)` keeps the `countQuery` fast and index-friendly).
2. For `GET /workouts/{workoutId}`:
   - Fetch `Workout` with `@EntityGraph(attributePaths = "sets")` via `findDetailedByIdAndUserId(workoutId, userId)` (single row, no pagination issue).
   - Batch-load all `ExerciseTemplate` rows for the distinct `exerciseId`s via `templateRepository.findAllById(...)`.
   - Batch-load `WorkoutAnomalyOverride` rows for `(userId, workout.hevyWorkoutId, exerciseKeys)` (or add `findByIdUserIdAndIdHevyWorkoutId(UUID userId, String hevyWorkoutId)` on `WorkoutAnomalyOverrideRepository`) to avoid per-exercise queries.
   - Group sets sequentially preserving `(exerciseIndex, exerciseId)` order (note `Workout.sets` already has `@OrderBy("exerciseIndex ASC, setIndex ASC")`).

</details>

#### Verification Checklist
- [ ] `V7__progression_read_indexes.sql` applies cleanly against Postgres 16 via Flyway.
- [ ] New MockMvc integration test (`ProgressionControllerIntegrationTest`) verifies:
  - `GET /workouts` pagination, sorting newest-first, `hasAnomalies=true` / `hasAnomalies=false` filtering, and tenant isolation.
  - `GET /workouts/{id}` returns ordered exercise blocks & sets (`setId`, `setType`, `calculatedE1rm`, `isAnomaly`, `overrideResolution`), and returns `404` for another user's `workoutId`.
  - `PATCH /workouts/{id}/exercises/{exId}/anomaly` flips all working sets, updates `totalVolumeKg`, persists `WorkoutAnomalyOverride`, recomputes `ExerciseProgressionState`, and returns `404` on cross-tenant or mismatched `exerciseId`.
- [ ] `sh ./mvnw -q test -Dtest=ModularityTests,ProgressionControllerIntegrationTest,ProgressionDashboardServiceTest` passes.

---

### Mission 5 — Exercise Time Series, Weekly Volume Charts, Dashboard Query Cleanup, Body Measurements & Hevy Status Enrichment (`progression`, `ingestion`)

**Goal:** Deliver all remaining read/chart/measurement endpoints required by Epic 6, fix the duplicate `@EntityGraph` query in `ProgressionDashboardService.getDashboard`, activate the dormant `V5` `body_measurements` table, and enrich the Hevy connection status payload.

#### Verified Codebase Traps
1. **Duplicate `@EntityGraph` query on dashboard cache miss:** In `ProgressionDashboardService.getDashboard` (`L71–L72`) and `ProgressionAnalyzer.computeAcwr` (`L153–L154`), both methods call `workoutRepository.findByUserIdAndStartedAtGreaterThanEqualOrderByStartedAtDesc(...)`, which carries `@EntityGraph(attributePaths = "sets")`. That hydrates every `WorkoutSet` row across 30 days **twice** just to compute 30-day volume, set count, anomaly boolean, and 28-day daily totals.
2. **Redis dashboard cache schema evolution:** Any change to `DashboardResponse` (e.g., if embedding `weeklyVolume`) would break Jackson deserialization of existing Redis payloads cached under `cache:dashboard:{userId}`. Either keep `DashboardResponse` backwards-compatible and serve weekly volume from its own endpoint, **or** bump the cache key prefix to `cache:dashboard:v2:{userId}` if `DashboardResponse` changes.
3. **`body_measurements` table already exists (`V5__init_progression_schema.sql#L53–L62`):** Exact columns: `id UUID`, `user_id UUID`, `taken_at TIMESTAMPTZ`, `weight_kg NUMERIC(5,2)`, `body_fat NUMERIC(4,2)`, `notes TEXT`, `created_at TIMESTAMPTZ`, indexed on `(user_id, taken_at DESC)`. **No Flyway migration is needed for body measurements.**
4. **`HevyConnectionController.ConnectionStatusResponse` omits metadata (`HevyConnectionController.java#L46–L48`):** Currently returns only `ConnectionStatus status`. Epic 6's Hevy card (`DESIGN_HANDOFF.md` §4.2, §5) needs `authType`, `lastSyncedAt`, and `errorMessage` (e.g., why status is `NEEDS_REAUTH`)—all already stored on `hevy_connections`.

#### API, Entity & Query Contracts

##### 1. `GET /api/v1/progression/exercises/{exerciseId}?limit=50`
- **Access check:** Load `ExerciseTemplate` via `templateRepository.findByIdAndUserId(exerciseId, userId)` → `404 Not Found` if missing or owned by another user.
- **Query param:** `limit` (default `50`, clamped `1..200`).
- **Response (`200 OK`):** `ExerciseDetailResponse`
  ```java
  public record ExerciseDetailResponse(
      UUID exerciseId,
      String exerciseTitle,
      @Nullable Double bestE1rmKg,
      TrendStatus trend,
      @Nullable Double suggestedNextWeightKg,
      @Nullable Instant updatedAt,
      List<ExerciseSessionPoint> sessions,
      List<ExerciseSessionPoint> flaggedSessions
  ) {
      public record ExerciseSessionPoint(
          UUID workoutId,
          String workoutTitle,
          Instant startedAt,
          @Nullable Double bestE1rmKg,
          @Nullable Double topWeightKg,
          @Nullable Integer topReps,
          double exerciseVolumeKg,
          boolean anomalous,
          @Nullable AnomalyResolution overrideResolution
      ) {}
  }
  ```
- **Contract rules:**
  - `sessions` contains the most recent `limit` workouts containing this exercise, **ordered oldest → newest** (`startedAt ASC`) for direct line-chart rendering.
  - Each `ExerciseSessionPoint` computes `bestE1rmKg = MAX(calculated_e1rm)` across non-warmup sets in that workout, `topWeightKg` / `topReps` from the best working set, `exerciseVolumeKg = SUM(weight_kg * reps)` across non-warmup sets, and `anomalous = BOOL_OR(is_anomaly)`.
  - `flaggedSessions` contains all sessions where `anomalous == true` (ordered newest → oldest for quick review list), clearly separated so the chart can plot clean sessions and highlight or toggle flagged sessions without hiding them from user recovery.

##### 2. `GET /api/v1/progression/volume/weekly?weeks=12`
- **Query param:** `weeks` (default `12`, clamped `1..52`).
- **Response (`200 OK`):** `List<WeeklyVolumePoint>` (zero-filled for idle weeks, ordered oldest → newest UTC Monday):
  ```java
  public record WeeklyVolumePoint(
      LocalDate weekStart,
      double totalVolumeKg,
      int workoutCount
  ) {}
  ```
- **SQL rule:** Aggregate in PostgreSQL using `DATE_TRUNC('week', started_at AT TIME ZONE 'UTC')::date`, `COALESCE(SUM(total_volume_kg), 0)`, and `COUNT(*)` over `[currentWeekMonday - (weeks - 1), now]`. Zero-fill missing Monday buckets in Java so charts never show misleading diagonal jumps across rest weeks.

##### 3. Dashboard Query Cleanup (`ProgressionDashboardService` + `ProgressionAnalyzer`)
- Replace `WorkoutRepository` usage inside `ProgressionAnalyzer.computeAcwr(userId)` with a lightweight projection (`findDailyVolumesSince(UUID userId, Instant since)` selecting only `w.startedAt` and `w.totalVolumeKg`) and `findFirstWorkoutStartedAt(UUID userId)` (`SELECT MIN(w.startedAt)`).
- Replace `ProgressionDashboardService.getDashboard`'s `@EntityGraph` fetch with a scalar aggregate query returning `(workoutId, title, startedAt, totalVolumeKg, totalSets, hasAnomalies)` — eliminating **both** full `workout_sets` entity hydrations on cache miss.

##### 4. Body Measurements CRUD (`progression`)
- **Entity:** `com.barbellic.progression.internal.domain.BodyMeasurement` mapped to `body_measurements` (`@GeneratedValue(strategy = GenerationType.UUID)`, `@PrePersist` for `createdAt`, standard getters/constructors, **no Lombok**).
- **Endpoints on `ProgressionController` (or `BodyMeasurementController`) under `/api/v1/progression/body-measurements`:**
  - `GET /api/v1/progression/body-measurements?days=90` (clamped `1..3650`, ordered `takenAt ASC` for chart rendering) → `List<BodyMeasurementResponse>`
  - `POST /api/v1/progression/body-measurements` → `201 Created` + `BodyMeasurementResponse`
  - `DELETE /api/v1/progression/body-measurements/{measurementId}` → `204 No Content` (`404 Not Found` if missing or owned by another user)
- **DTOs & Validation:**
  ```java
  public record CreateBodyMeasurementRequest(
      Instant takenAt,
      @Nullable Double weightKg,
      @Nullable Double bodyFat,
      @Nullable String notes
  ) {}

  public record BodyMeasurementResponse(
      UUID id,
      Instant takenAt,
      @Nullable Double weightKg,
      @Nullable Double bodyFat,
      @Nullable String notes,
      Instant createdAt
  ) {}
  ```
  Validate (`400 Bad Request`): `takenAt != null`, at least one of `weightKg` or `bodyFat` is non-null, `weightKg` in `(0.0, 500.0]`, `bodyFat` in `[1.0, 75.0]`, `notes` blank-trimmed and `<= 1000` chars.

##### 5. Hevy Connection Status Enrichment (`ingestion`)
- **Endpoint:** `GET /api/v1/connections/hevy/status` (and keep `POST /api/v1/connections/hevy` return shape compatible or aligned).
- Expand `HevyConnectionController.ConnectionStatusResponse` to:
  ```java
  public record ConnectionStatusResponse(
      ConnectionStatus status,
      @Nullable AuthType authType,
      @Nullable Instant lastSyncedAt,
      @Nullable String errorMessage
  ) {}
  ```
- Note: Check `HevyConnectionControllerIntegrationTest.java#L104–L106` — existing assertion `jsonPath("$.status").value("DISCONNECTED")` remains valid! Update `POST /api/v1/connections/hevy` response to populate `ConnectionStatusResponse` from `ConnectionService.getConnectionDetails(userId)` (so `lastSyncedAt` after initial auto-sync is returned immediately).

<details>
<summary>Implementation hints (native projections & Hibernate/Postgres date_trunc types)</summary>

1. PostgreSQL `DATE_TRUNC('week', started_at AT TIME ZONE 'UTC')::date` returns `java.sql.Date` or `java.time.LocalDate` depending on driver/Hibernate mapping. Map projection getter as `LocalDate getWeekStart()` (verify via `@SpringBootTest` against Testcontainers Postgres 16).
2. In `ExerciseDetailResponse`, note that an exercise may exist in `exercise_templates` before having any `ExerciseProgressionState` row if only warmup sets were logged — default `trend` to `TrendStatus.INSUFFICIENT` and nullable metrics to `null` rather than throwing `404`.
3. For `BodyMeasurement` BigDecimal mapping: schema defines `weight_kg NUMERIC(5,2)` (max `999.99`) and `body_fat NUMERIC(4,2)` (max `99.99`). Always round via `BigDecimal.valueOf(val).setScale(2, RoundingMode.HALF_UP)`.
4. If you add `weeklyVolume` directly inside `DashboardResponse`, change Redis key from `"cache:dashboard:" + userId` to `"cache:dashboard:v2:" + userId` across `WorkoutIngestionService` and `ProgressionDashboardService`. If kept solely on `GET /api/v1/progression/volume/weekly`, existing `DashboardResponse` contract stays 100% unchanged.

</details>

#### Verification Checklist
- [ ] `sh ./mvnw -q test -Dtest=ModularityTests,ProgressionControllerIntegrationTest,ProgressionDashboardServiceTest,HevyConnectionControllerIntegrationTest` passes.
- [ ] Integration tests verify:
  - Cross-tenant `GET /exercises/{id}` and `DELETE /body-measurements/{id}` return `404`.
  - Weekly volume zero-fills gaps across 12 weeks and reflects anomalous-set exclusion.
  - `getDashboard` executes **zero** per-workout `workout_sets` lazy/duplicate queries on cache miss.
  - `GET /api/v1/connections/hevy/status` returns `authType`, `lastSyncedAt`, and `errorMessage` for `NEEDS_REAUTH` and `CONNECTED` users.

---

## Part 3: Portfolio-Grade Security & Operational Hardening

---

### Mission 6 — SPA CSRF, Secret Hygiene, Crypto Unification & RFC 7807 `ProblemDetail` (`shared`, `identity`, `ingestion`, all controllers)

**Goal:** Enable production-grade SPA CSRF protection for cookie-authenticated routes, eliminate hardcoded secrets from `application.yaml`, consolidate duplicate AES-256-GCM implementations, and standardize every controller error response on RFC 7807 `ProblemDetail`.

#### Verified Codebase Traps
1. **CSRF is globally disabled (`SecurityConfig.java#L29`):** Currently `.csrf(AbstractHttpConfigurer::disable)`. Cookie auth (`bb_access_token` / `bb_refresh_token`) uses `SameSite=Lax`, which blocks cross-site `POST`s in modern browsers *except* top-level navigations or same-site subdomain attacks — portfolio & security reviewers expect explicit double-submit SPA CSRF protection.
2. **Hardcoded secrets in `application.yaml`:**
   - `application.yaml#L15`: `password: ${POSTGRES_PASSWORD:barbellic_password}`
   - `application.yaml#L24`: `uri: ${MONGO_URI:mongodb://barbellic:barbellic_password@...}`
   - `application.yaml#L37`: `password: ${REDIS_PASSWORD:barbellic_password}`
   - `application.yaml#L63`: `secret-key: "${BARBELLIC_ENCRYPTION_KEY:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=}"`
   - `application.yaml#L58`: `barbellic.auth.cookie.secure: false` (insecure default if deployed to prod without overriding).
3. **Duplicate AES-256-GCM classes:**
   - `com.barbellic.shared.crypto.AesGcmSecretEncryptor` (used by `coach` and `notification`)
   - `com.barbellic.ingestion.internal.security.AesGcmTokenEncryptor` (used by `HevyTokenService`, `HevySyncService`, `HevyConnectionControllerIntegrationTest`)
   - Wire formats are identical (Base64 `[12-byte IV || AES-GCM ciphertext + 128-bit tag]`), so existing Redis tokens remain 100% readable after unification.
4. **Inconsistent error payloads:**
   - `CustomAuthenticationEntryPoint` & `CustomAccessDeniedHandler` emit `application/problem+json` (`ProblemDetail` with `type: https://barbellic.com/errors/...`, `title`, `status`, `detail`, `path`).
   - `AuthController.java` (`L56, L64, L87, L102, L113`) returns **raw strings** (`"Public registration is disabled."`, `"Unable to complete registration."`, etc.).
   - `AuthControllerIntegrationTest.java` (`L96, L194, L200`) explicitly asserts `jsonPath("$").value("...")` on those raw strings and will fail when converted to `ProblemDetail`.
   - `ConnectionService.java#L43` and `HevySyncService.java#L60–L72` throw bare `IllegalStateException`, returning `500 Internal Server Error` instead of `409 Conflict` / `400 Bad Request`.

#### Architecture & Implementation Contracts

##### 1. SPA CSRF Strategy (`SecurityConfig.java`)

```mermaid
flowchart TD
    Req["Incoming HTTP Request"] --> AuthHdr{"Has Authorization:\nBearer ... header?"}
    AuthHdr -->|Yes| Bypass["Skip CSRF\n(stateless CLI / API token)"]
    AuthHdr -->|No| Public{"POST /api/v1/auth/login\nPOST /api/v1/auth/register\nPOST /api/v1/webhooks/telegram?"}
    Public -->|Yes| Bypass
    Public -->|No| Method{"Safe method\nGET/HEAD/OPTIONS?"}
    Method -->|Yes| Issue["Ensure XSRF-TOKEN cookie\nvia CsrfCookieFilter"]
    Method -->|No| Verify["Verify X-XSRF-TOKEN header\n== XSRF-TOKEN cookie\n(includes /auth/refresh & /auth/logout)"]
```

- **Spring Security 7 SPA Configuration:**
  - `CookieCsrfTokenRepository csrfRepo = CookieCsrfTokenRepository.withHttpOnlyFalse();`
    - Set `cookiePath("/")`, `secure(cookieSecure)` (wired from `@Value("${barbellic.auth.cookie.secure}")`), and `sameSite("Lax")` via `setCookieCustomizer(...)`.
  - Use `SpaCsrfTokenRequestHandler` (subclassing `CsrfTokenRequestAttributeHandler` / `XorCsrfTokenRequestAttributeHandler` per Spring Security SPA docs so header tokens work cleanly with `CookieCsrfTokenRepository` while BREACH protection still applies where appropriate).
  - Add a `OncePerRequestFilter` (`CsrfCookieFilter`) registered after `BasicAuthenticationFilter` that calls `((CsrfToken) request.getAttribute(CsrfToken.class.getName())).getToken()` so deferred CSRF tokens materialize on `GET /api/v1/auth/me` before the Next.js PWA issues its first mutation.
  - Configure `csrf.ignoringRequestMatchers(...)` for:
    - `request -> { String auth = request.getHeader(HttpHeaders.AUTHORIZATION); return auth != null && auth.startsWith("Bearer "); }`
    - `PathPatternRequestMatcher` / `AntPathRequestMatcher` for `POST /api/v1/auth/login`, `POST /api/v1/auth/register`, `POST /api/v1/webhooks/telegram`.
  - **Do NOT exempt** `POST /api/v1/auth/refresh` or `POST /api/v1/auth/logout` — both rely on `HttpOnly` cookies (`bb_refresh_token`), so cookie-CSRF must protect them.
  - Wire CSRF `AccessDeniedException` failures cleanly (Spring Security routes `InvalidCsrfTokenException` / `MissingCsrfTokenException` to `CustomAccessDeniedHandler`, producing `403` `ProblemDetail`!).
- **MockMvc Test Impact:** Update cookie-authenticated `POST`/`PUT`/`PATCH`/`DELETE` calls in `AuthControllerIntegrationTest` (`/refresh`, `/logout`), `CoachControllerIntegrationTest`, `HevyConnectionControllerIntegrationTest`, and `NotificationConnectionControllerIntegrationTest` to attach `.with(csrf())` (from `SecurityMockMvcRequestPostProcessors.csrf()`). Keep `TelegramWebhookControllerIntegrationTest` without `.with(csrf())` to prove the webhook exemption works, and add explicit tests proving:
  - Cookie-authenticated mutation *without* `X-XSRF-TOKEN` fails with `403` `application/problem+json`.
  - `Authorization: Bearer <jwt>` mutation *without* CSRF cookie/header succeeds.

##### 2. Secret Hygiene & Fail-Fast Startup
- **`backend/src/main/resources/application.yaml`:**
  - Strip hardcoded secret fallbacks: use `${POSTGRES_PASSWORD}`, `${MONGO_URI}`, `${REDIS_PASSWORD}`, `${BARBELLIC_ENCRYPTION_KEY}`.
  - Flip cookie default: `barbellic.auth.cookie.secure: ${BARBELLIC_COOKIE_SECURE:true}`.
- **Dev & Test Configuration:**
  - Add root `.env.example` (committed) documenting `POSTGRES_PASSWORD`, `MONGO_URI`, `REDIS_PASSWORD`, `BARBELLIC_ENCRYPTION_KEY`, `BARBELLIC_COOKIE_SECURE`, `BARBELLIC_AI_*`, `BARBELLIC_NOTIFICATION_*`.
  - Add `backend/src/main/resources/application-local.yaml` to `.gitignore` (and document `SPRING_PROFILES_ACTIVE=local` for local dev with `secure: false` and compose dev passwords).
  - Add `backend/src/test/resources/application.yaml` providing deterministic test-only values (`barbellic.encryption.secret-key`, `barbellic.auth.cookie.secure: false`) so `./mvnw test` with Testcontainers runs zero-config without touching prod defaults.
  - Update `compose.yaml` to read `${POSTGRES_PASSWORD}`, `${MONGO_INITDB_ROOT_PASSWORD}`, `${REDIS_PASSWORD}` from `.env` (or `${VAR:?set VAR in .env}`) and replace `provectuslabs/kafka-ui:latest` with a pinned tag (e.g., `v0.7.2`).
- **`AesGcmSecretEncryptor` startup validation:** Reject `null`, blank, or non-Base64 keys with `IllegalStateException("BARBELLIC_ENCRYPTION_KEY must be set to a 32-byte Base64-encoded AES-256 key")` before checking `decoded.length != 32`.

##### 3. Unify AES-256-GCM Encryption (`shared` + `ingestion`)
- Migrate `HevyTokenService`, `HevySyncService`, and `HevyConnectionControllerIntegrationTest` to inject `com.barbellic.shared.crypto.AesGcmSecretEncryptor`.
- Delete `com.barbellic.ingestion.internal.security.AesGcmTokenEncryptor`.
- Replace `AesGcmTokenEncryptorTest` with `com.barbellic.shared.AesGcmSecretEncryptorTest` testing round-trip encrypt/decrypt, random IV uniqueness, tamper detection (`SecretEncryptionException`), and startup rejection of blank / 16-byte / non-Base64 keys.

##### 4. RFC 7807 `ProblemDetail` Standardization
- Set `spring.mvc.problemdetails.enabled: true` in `application.yaml`.
- Create `com.barbellic.shared.web.GlobalExceptionHandler` (`@RestControllerAdvice` extending `ResponseEntityExceptionHandler`) — valid across all modules because `shared` is `ApplicationModule.Type.OPEN` (`shared/package-info.java`).
  - Handle `ResponseStatusException` (preserving status + detail + setting `type` + `path`), `IllegalArgumentException` → `400`, `NoSuchElementException` → `404`, and `AccessDeniedException` (rethrow so `CustomAccessDeniedHandler` handles security or emit `403` `ProblemDetail`).
- Introduce domain-specific exception types (or map cleanly):
  - `AuthController`: replace all 5 plain-text `ResponseEntity.status(...).body("...")` calls (`L56, L64, L87, L102, L113`) with RFC 7807 `ProblemDetail` responses (e.g., `403` `type: https://barbellic.com/errors/registration-disabled`, `title: "Registration Disabled"`, `detail: "Public registration is disabled."`, `path: "/api/v1/auth/register"`).
  - `ConnectionService` / `HevySyncService`: throw `ResponseStatusException(HttpStatus.CONFLICT, ...)` (or `HevyConflictException` mapped to `409 Conflict` in `GlobalExceptionHandler`) instead of bare `IllegalStateException` (`500`) when linking an already-connected account or syncing a disconnected/reauth-needed account.
- Update `AuthControllerIntegrationTest` (`L96, L194, L200`) to assert `application/problem+json`, `$.status`, `$.title`, `$.detail`, and add a test with `@TestPropertySource(properties = "barbellic.auth.registration-enabled=false")` asserting `403` `ProblemDetail`.

<details>
<summary>Implementation hints (Spring Security 7 SpaCsrfTokenRequestHandler & ProblemDetail helper)</summary>

1. In Spring Security 7, `XorCsrfTokenRequestAttributeHandler.resolveCsrfTokenValue` resolves `Xor` tokens, while SPA cookies read the raw cookie value into `X-XSRF-TOKEN`. The standard Spring Security SPA `CsrfTokenRequestHandler` delegates `handle(...)` to `XorCsrfTokenRequestAttributeHandler` (to protect BREACH when rendered in forms) and in `resolveCsrfTokenValue(HttpServletRequest, CsrfToken)` checks `StringUtils.hasText(request.getHeader(csrfToken.getHeaderName()))` to delegate to `CsrfTokenRequestAttributeHandler.resolveCsrfTokenValue(...)` (plain header) before falling back to `XorCsrfTokenRequestAttributeHandler`.
2. Ensure `CookieBearerTokenResolver` continues resolving Bearer tokens *before* or alongside CSRF exemption: when `Authorization: Bearer ...` is present, both CSRF is bypassed **and** `CookieBearerTokenResolver` should check `Authorization` header cleanly (note: currently `CookieBearerTokenResolver.java#L18–L29` checks `bb_access_token` cookie *first*, then falls back to `DefaultBearerTokenResolver`! Keep that awareness when sending both cookies and a Bearer header in mixed clients/tests).
3. Include `package-info.java` with `@org.jspecify.annotations.NullMarked` in `com.barbellic.shared.web`.

</details>

#### Verification Checklist
- [ ] `sh ./mvnw -q test -Dtest=ModularityTests,AesGcmSecretEncryptorTest,AuthControllerIntegrationTest,HevyConnectionControllerIntegrationTest,CoachControllerIntegrationTest,NotificationConnectionControllerIntegrationTest,TelegramWebhookControllerIntegrationTest` passes.
- [ ] Booting with unset `BARBELLIC_ENCRYPTION_KEY` or a 16-byte key fails immediately at startup with a clear error message.
- [ ] `grep -rn "barbellic_password\|MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY" backend/src/main/` returns zero matches.

---

### Mission 7 — Operational Cleanup, Poller Scheduling, Resilience4j Boot 4.2 Verification & Documentation Sync

**Goal:** Eliminate blocking sleep in `JitteredWorkoutPoller`, resolve Resilience4j + Boot 4.2 edge cases (including silent `lastSyncedAt` advancement on Hevy fallback), fix executable/testcontainer quirks, un-ignore `docs/` in git, and bring all repository documentation into 100% sync with `backend/`.

#### Verified Codebase Findings
1. **Blocking scheduler sleep & sequential loop (`JitteredWorkoutPoller.java#L31–L48`):** `@Scheduled(cron = "0 0,30 * * * *")` runs `TimeUnit.SECONDS.sleep(jitterSeconds)` (15–240s) synchronously inside the scheduler thread (`spring.task.scheduling.pool.size: 4`), then calls `hevySyncCoordinator.syncUserWorkouts(conn.getUserId())` sequentially. Also retains an unused `import com.barbellic.ingestion.internal.service.HevySyncService;` (`L7`).
2. **Resilience4j `2.2.0` on Spring Boot `4.2.0` (`pom.xml#L103–L110`):**
   - **What DOES work (empirically verified via `-Ddebug`):** `aspectjweaver` + `AopAutoConfiguration` (`CglibAutoProxyConfiguration`) + `CircuitBreakerAutoConfiguration` + `RateLimiterAutoConfiguration` all activate cleanly; `CircuitBreakerAspect` and `RateLimiterAspect` beans are created and proxy `ResilientHevyClient` and `SpringAiCoachingAdapter`.
   - **What silently skips:** `CircuitBreakersHealthIndicatorAutoConfiguration` and `RateLimitersHealthIndicatorAutoConfiguration` fail `@ConditionalOnClass` because Spring Boot 4 relocated `HealthIndicator` out of `org.springframework.boot.actuate.health` (`spring-boot-actuator-autoconfigure:4.2.0` uses updated Boot 4 packages). No crash occurs, but `/actuator/health` won't include Resilience4j breaker states without custom indicators or upgrading when `resilience4j-spring-boot4` ships.
   - **Real logic trap (`ResilientHevyClient.java#L242–L248` + `HevySyncService.java#L129–L131`):** When `hevyApi` circuit breaker opens or trips `hevyFallback`, `ResilientHevyClient` logs a warning and returns `HevyWorkoutsResponse.empty()`. `HevySyncService` treats empty responses identically to "no new workouts" and updates `connection.setLastSyncedAt(Instant.now())` — permanently advancing the `since` cursor (`lastSyncedAt - 3 days`) past workouts that were missed during a prolonged Hevy outage.
3. **Minor repo friction:**
   - `backend/mvnw` does not have executable permissions (`-rw-rw-r--` → `sh ./mvnw` worked; `./mvnw` gave `Permission denied`).
   - `TestcontainersConfiguration.java#L35` uses `apache/kafka-native:3.8.0` while `compose.yaml#L82` uses `apache/kafka:3.9.0`.
   - `.gitignore#L96` ignores the entire `docs/` folder, preventing architectural docs, ADRs, and this guide from being committed.

#### Implementation Contract

##### 1. Non-Blocking `JitteredWorkoutPoller` (`ingestion`)
- Remove unused `HevySyncService` import (`JitteredWorkoutPoller.java#L7`).
- Inject Spring's `TaskScheduler` into `JitteredWorkoutPoller`:
  - `@Scheduled(cron = "0 0,30 * * * *")` only picks `int jitterSeconds = ThreadLocalRandom.current().nextInt(15, 241)` and schedules `taskScheduler.schedule(this::runPollCycle, Instant.now().plusSeconds(jitterSeconds))` — freeing the cron thread in <1 ms.
  - Inside `runPollCycle()`, fetch `CONNECTED` users and execute syncs concurrently on virtual threads (`Executors.newVirtualThreadPerTaskExecutor()`) bounded by a `Semaphore(4)` so Hevy's `30 req/min` rate limiter isn't stampeded.
- **Multi-replica note (ADR / Epic 7 readiness):** Currently `HevySyncCoordinator` already guards per-user syncs with Redis `SETNX lock:sync:{userId}` (`LOCK_TTL = 5m`). If running multiple backend replicas, add ShedLock (`net.javacrumbs.shedlock:shedlock-spring` + `shedlock-provider-redis-spring`) around `@Scheduled` so only one replica schedules each half-hour tick.

##### 2. Resilience4j Hardening & Verification Test
- Fix `ResilientHevyClient.hevyFallback`: throw a dedicated exception (e.g., `HevyUpstreamUnavailableException` extending `RuntimeException`) on non-`HevyReauthRequiredException` failures so `HevySyncService.syncUserWorkouts` rolls back / skips advancing `lastSyncedAt`, while `JitteredWorkoutPoller` catches and logs it cleanly per user without aborting other users.
- Add a Spring Boot test (`Resilience4jWiringIntegrationTest`) asserting:
  - `AopUtils.isAopProxy(resilientHevyClient)` and `AopUtils.isAopProxy(springAiCoachingAdapter)` are `true`.
  - `@RateLimiter` and `@CircuitBreaker` registries contain `hevyApi` and `llmApi` with properties matching `application.yaml`, and repeated failures transition `hevyApi` to `OPEN` and invoke `hevyFallback`.
- Keep `resilience4j-spring-boot3:2.2.0` pinned with a comment in `pom.xml` noting the Boot 4 `HealthIndicator` package mismatch, and plan upgrade once official `resilience4j-spring-boot4` GA is adopted (or add a tiny custom Boot 4 `HealthIndicator` reading `CircuitBreakerRegistry` in Epic 7).

##### 3. Repo Hygiene & `.gitignore` Fix
- `git update-index --chmod=+x backend/mvnw` (verify `./mvnw -v` works directly).
- Align `TestcontainersConfiguration` Kafka image with `compose.yaml` (`apache/kafka-native:3.9.0` or `apache/kafka:3.9.0` verified with Testcontainers `KafkaContainer`).
- Update `.gitignore#L96`: remove `docs/` from `.gitignore` (optionally keep `docs/*.local.md` ignored if personal scratch notes are desired).

##### 4. Documentation Sync Checklist (`ARCHITECTURE.md`, `BACKLOG.md`, `PLAN_VS_ACTUAL.md`, `DESIGN_HANDOFF.md`)

Check off every item below once reconciled in `docs/`:

- [ ] **Platform versions:** Update Spring Boot `4.1` → **`4.2.0`**, Java `25`, Spring Modulith `2.1.1`, Spring AI `2.1.0`, Jackson 3 (`tools.jackson.*`).
- [ ] **Cookie & CSRF contracts:** Replace any `hc_access_token` references with **`bb_access_token`** / **`bb_refresh_token`**; document `HttpOnly` + `SameSite=Lax` + `Secure` default `true` in prod (`false` in `local`/tests), plus **`XSRF-TOKEN`** / **`X-XSRF-TOKEN`** SPA CSRF strategy.
- [ ] **Enums reconciled:**
  - `AuthType`: `OAUTH_CREDENTIALS`, `PRO_API_KEY`, **`CSV_IMPORT`** (replace `CSV_ONLY`).
  - `TrendStatus`: `GAINING`, `PLATEAU`, `DECLINING`, **`INSUFFICIENT`** (replace `INSUFFICIENT_DATA`; keep `AcwrZone.INSUFFICIENT_DATA`).
- [ ] **Kafka topology (6 topics + 6 `.dlt` topics):** Document `hevy.workouts.synced`, `hevy.workouts.analyzed`, `hevy.coach.report.ready`, `hevy.system.alert`, `hevy.athlete.reply.received`, `hevy.anomaly.feedback` (each with `.dlt` suffix via `@RetryableTopic(attempts = "3")`), keyed by `userId`, residing in owning module `*.event` packages (`ingestion.event`, `progression.event`, `coach.event`) plus `shared.event` (`InboundAthleteReplyEvent`, `AnomalyFeedbackEvent`).
- [ ] **Endpoint corrections:**
  - Telegram webhook path: **`POST /api/v1/webhooks/telegram`** (with `X-Telegram-Bot-Api-Secret-Token`, not `/api/webhooks/telegram`).
  - Discord webhook endpoint: **`PUT /api/v1/connections/discord`** (fix `DESIGN_HANDOFF.md` §4.3 & §8 which currently write `PUT …/notifications/discord`).
  - Add new Mission 4–5 endpoints (`GET /progression/workouts`, `GET /progression/workouts/{workoutId}`, `PATCH /progression/workouts/{workoutId}/exercises/{exerciseId}/anomaly`, `GET /progression/exercises/{exerciseId}`, `GET /progression/volume/weekly`, `GET/POST/DELETE /progression/body-measurements`) and enriched `GET /connections/hevy/status`.
  - Document RFC 7807 `ProblemDetail` (`application/problem+json`) across all errors including `403 registration-disabled` and `409` connection conflicts.
- [ ] **Architecture & implementation updates:**
  - Remove fictional `IdentityFacade` and `ProgressionFacade` from diagrams/trees; document `@CurrentUser AuthenticatedUser` (single `Role` enum), controller placement in `*.internal.controller`, and `shared.crypto.AesGcmSecretEncryptor`.
  - Document V4 Postgres `hevy_workout_sync_state` (`payload_hash`), globally disabled Spring Data Redis repositories (`StringRedisTemplate`), equipment-agnostic outlier detection (`±25%` vs 4-session median, excluding anomalous sets from `totalVolumeKg` & ACWR), and `workoutStartedAt` volume bucketing.
  - Update `PLAN_VS_ACTUAL.md` §8 & §10 so `AnomalyFeedbackConsumer` and `DiscordNotificationAdapter` reflect their Epic 5 completion + Mission 1/3 hardening.
  - Remove or annotate unbuilt/stubbed features per the **Scope Decision Box** below before handing `DESIGN_HANDOFF.md` to Epic 6.

#### Verification Checklist
- [ ] `./mvnw -q test` (full test suite including `ModularityTests`, `BarbellicApplicationTests`, and `Resilience4jWiringIntegrationTest`) passes end-to-end.
- [ ] `git ls-files docs/` shows tracked documentation files ready to commit.

---

## Part 4: Explicit Scope Decision Box (Do Not Implement Yet)

> [!NOTE]
> **Decision Gate:** Do **not** start implementing these three features yet. Decide whether to **Build now**, **Defer to post-Epic 6**, or **Prune from `DESIGN_HANDOFF.md` & `BACKLOG.md`** before starting the Next.js PWA so the frontend never builds dead UI panels against missing APIs.

| Feature | Current Code State | Implementation Effort | Portfolio Value | Key Risks / Dependencies | Recommendation |
|---|---|---|---|---|---|
| **1. Muscle-group radar chart** | **Unbuilt.** No `muscle_group` field exists in `HevyWebWorkoutsResponse`, `HevyProWorkoutsResponse`, `WorkoutSyncedEvent`, `exercise_templates` (`V5`), or `DashboardResponse`. | **Medium** (~1–2 days): Add `muscle_group` + `secondary_muscles` to `V8` migration on `exercise_templates`; fetch `/v1/exercise_templates` for Pro API (Web API exercises already include template metadata fields); expose aggregated sets/volume-per-muscle endpoint; backfill existing templates. | **High.** A Push/Pull/Legs/Core volume balance radar chart is visually distinctive on a strength-analytics dashboard and showcases real domain modeling. | Hevy Pro API `/v1/workouts` omits `muscle_group`, requiring extra cached lookups against `/v1/exercise_templates` (watch `30 req/min` rate limit during backfill). Custom user exercises may map to `"other"`. | **Build right after Missions 1–7 (or Phase 2 of Epic 6)** if you want the dashboard screenshot to match the original pitch; otherwise prune the radar widget from `DESIGN_HANDOFF.md` §4.6/§5/§7. |
| **2. CSV import** | **Stubbed only.** `AuthType.CSV_IMPORT` exists in `V2` & enum; `HevyConnectionController` constructs `new CsvImportAuth(null)` (`L61`); `HevySyncService` returns `SKIPPED_CSV` (`L66–L68`). **Zero** upload endpoint, CSV parser, or duplicate-handling pipeline exists. | **Medium–High** (~2–3 days): Multipart upload controller (`POST /api/v1/connections/hevy/csv`), streaming CSV parser (Hevy export column quirks + locale decimals/lb-to-kg conversion), deterministic synthetic `hevy_workout_id` hashing for idempotency, rate/size limits, and batched `WorkoutSyncedEvent` publishing (preventing Playwright/HTTP issues, must reuse Mission 2 `workoutStartedAt` bucketing). | **Medium.** Useful onboarding story for privacy-minded users or reviewers without a Hevy account, and cleans up a half-wired stub (`AuthType.CSV_IMPORT`). | Hevy CSV export format can shift silently across app versions; multi-thousand-row CSV upload can spike Kafka/Postgres/Coach LLM calls if not throttled (`PROMPT_PACK_ONLY` or async import job). | **Either prune `CSV_IMPORT` from the UI now or build a clean server-side importer.** Leaving `CSV_IMPORT` selectable in the UI when it does nothing is worse than removing it; if keeping lean for Epic 6, drop `CSV_IMPORT` from the onboarding UI and add a real sample-data demo seeder or defer CSV to v1.1. |
| **3. Routine push-back** (`POST /api/v1/progression/routines/{id}/apply-progression`) | **Unbuilt.** `HevyApiClient` has no `/v1/routines` `GET` or `PUT` methods (`HevyApiClient.java#L21–L51`), no routines table exists, and `ProgressionController` has no routine endpoints. | **Medium** (~2 days) + high integration risk: Requires Hevy PRO API key (`PUT /v1/routines/{routineId}`), fetching existing routine structure so untouched exercises/notes aren't wiped, mapping `exerciseTemplateId` → `suggestedNextWeightKg`, plus explicit read-only guardrails when `authType != PRO_API_KEY`. | **Medium–High (concept) / Low (usability for most users).** Looks impressive as "closed-loop auto-regulation," **but** fails for free-tier Hevy users (`OAUTH_CREDENTIALS`), because Hevy's official write API is PRO-only. | **Destructive write risk:** Hevy's `PUT /v1/routines/{id}` replaces the full routine payload — a partial payload bug can overwrite a user's routine sets/reps/rest timers in production. Cannot be tested safely without a paid Hevy PRO account. | **Defer or Prune before Epic 6.** Do **not** put an "Apply Weights to Hevy" button in Epic 6 unless you hold an active Hevy PRO key to test `PUT /v1/routines/{id}` live. Surface `suggestedNextWeightKg` clearly in the PWA workout/exercise cards as a clean, zero-risk recommendation. |
