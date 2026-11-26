# Barbellic: Design Handoff

Audience: an AI or designer building the UI/UX for the Barbellic PWA.
Sources: backend source in `backend/`, Flyway migrations `V1`–`V7`, `compose.yaml`, and [plan-vs-actual](./PLAN_VS_ACTUAL.md).
Status legend: ✅ built and hardened in backend · ⏸️ deferred scope decision (do NOT assume live API in Epic 6 v1) · ⬜ planned. The frontend does not exist yet (no `frontend/` directory).

---

## 1. Product in one paragraph

Barbellic is a **self-hosted workout analytics, progression auto-regulation and AI coaching platform built around the Hevy workout-tracking app**. It pulls the user's Hevy workouts automatically and computes strength trends. After each workout it sends a coaching analysis to the user's chat app (Telegram and/or Discord). The user can reply on Telegram (or log a note in the PWA) with how they feel (sleep, pain, fatigue), and those notes feed the next analysis. The **Next.js mobile-installable PWA** is the visual home for charts, workout history/detail, body measurements, connections and settings. It is the only part still to be designed and built.

**Audience:** lifters who log in Hevy. Many are self-hosters, so they are technical, privacy-minded and often have no paid AI key. The project is also a portfolio piece, so visual polish matters.

**Design principles implied by the backend & specs:**
- Mobile-first and installable (Android and iOS PWA). Most use is on a phone, right after a workout.
- **Zero friction.** Outlier corrections are 1 tap at the exercise-in-workout level, with no modals or gym-setup forms.
- **Works without paid AI.** Copy-to-clipboard "Prompt Pack" is a first-class path, not a fallback afterthought.
- Dense and glanceable. Chart-heavy, with colored status badges.
- Honest states. Flows can be partially connected, so empty, `NEEDS_REAUTH`, upstream-unavailable (`503`), and "AI not configured (`PROMPT_PACK_ONLY`)" states must be designed clearly.

---

## 2. Users and roles

Each user holds a single `Role` (`ROLE_USER` or `ROLE_ADMIN`):

| Role | Capabilities |
|---|---|
| `ROLE_USER` | Own account, own workouts, own body measurements, own connections, own coaching reports |
| `ROLE_ADMIN` | Everything above, plus global AI provider/model/API-key settings (`/api/v1/admin/coach/settings`) |

- Multi-tenant. Every query is scoped by `userId` and cross-tenant resource lookups return `404 Not Found` (`application/problem+json`).
- Public registration can be disabled by the self-hoster (`barbellic.auth.registration-enabled=false`, returning `403` `ProblemDetail` with type `https://barbellic.com/errors/registration-disabled`). The register screen must handle that error cleanly.
- An account can exist with **zero connections**. Disconnecting Hevy never deletes history.

---

## 3. How it works (end-to-end flow)

```mermaid
flowchart LR
  H[Hevy] -->|"non-blocking poll every 30 min (15-240s jitter)"| I[Ingestion]
  I -->|"WorkoutSyncedEvent (hevy.workouts.synced)"| P[Progression: math + outlier check]
  P -->|"WorkoutAnalyzedEvent (hevy.workouts.analyzed)"| C[Coach: AI report or Prompt Pack]
  C -->|"CoachReportReadyEvent (hevy.coach.report.ready)"| N[Notification: Telegram / Discord]
  N -->|"user reply (hevy.athlete.reply.received)"| C
  N -->|"outlier feedback (hevy.anomaly.feedback)"| P
  PWA[Next.js PWA] <-->|REST + SPA CSRF| P
  PWA <--> C
  PWA <--> N
  PWA <--> I
```

1. **Sync.** Every ~30 min a lightweight cron triggers `JitteredWorkoutPoller`, which schedules a deferred virtual-thread poll cycle 15–240 s later (bounded concurrency) for every `CONNECTED` user. There is also an on-demand sync (`POST /api/v1/connections/hevy/sync`). New or changed workouts are detected by SHA-256 content hash (`hevy_workout_sync_state`).
2. **Analyze.** Workouts and sets are persisted, each working 1–12 rep set gets a Brzycki e1RM, statistical outliers (`±25%` vs prior 4 clean sessions) are flagged and excluded from `totalVolumeKg`, ACWR, trends, and PRs, and `exercise_progression_states` are recomputed.
3. **Coach.** A report is generated via OpenAI-compatible AI config (or gracefully falls back to a deterministic Markdown Prompt Pack when unconfigured or circuit-breaker open), incorporating 4-week volume trends bucketed by `workoutStartedAt` and the last 14 days of athlete context notes.
4. **Notify.** The report is sent to Telegram (MarkdownV2 with inline buttons) and/or Discord (webhook embeds, outbound-only). Telegram replies feed `hevy.athlete.reply.received`; Telegram inline button taps publish `hevy.anomaly.feedback` back into `progression` to update `is_anomaly`, workout clean volume, `exercise_progression_states`, and the dashboard cache.
5. **Review in PWA.** The user reviews dashboard KPIs, weekly volume bars/areas, ACWR gauge, body-weight/body-fat trends, paginated workouts, workout set tables with 1-tap outlier toggles, per-exercise e1RM history, and AI reports / Prompt Packs.

---

## 4. Feature inventory

### 4.1 Account, auth & error contract ✅ (backend)
- Register, login, refresh and logout. Passwords use Argon2id; JWTs are RS256.
- Session uses **`bb_access_token`** (15 min) and **`bb_refresh_token`** (30 days with Redis rotation) cookies: `HttpOnly`, `SameSite=Lax`, and `Secure=true` by default (`BARBELLIC_COOKIE_SECURE=false` in local dev/test). Refresh-token reuse revokes the entire token family.
- **SPA CSRF enabled (`SecurityConfig`):** GET/authenticated calls issue non-`HttpOnly` `XSRF-TOKEN` (`Path=/`, `SameSite=Lax`). Cookie-authenticated `POST`/`PUT`/`PATCH`/`DELETE` requests (including `/api/v1/auth/refresh` and `/api/v1/auth/logout`) must send the matching **`X-XSRF-TOKEN`** header. Exempted: `Authorization: Bearer <jwt>`, `POST /api/v1/auth/login`, `POST /api/v1/auth/register`, and `POST /api/v1/webhooks/telegram`.
- **Unified error contract:** Every error across all modules returns RFC 7807 `application/problem+json` (`type`, `title`, `status`, `detail`, `path`). Missing/invalid CSRF or forbidden admin access returns `403`; unauthenticated returns `401`; cross-tenant or missing resource returns `404`; connection state conflicts return `409`; Hevy upstream outages return `503`.
- `GET /api/v1/auth/me` returns `{ userId, email, role }` and materializes `XSRF-TOKEN` for the PWA.
- **UI needs:** register (handling `403 registration-disabled`), login, logout, silent token refresh preserving `X-XSRF-TOKEN` header on every cookie-authenticated mutation.

### 4.2 Hevy connection ✅ (backend), ⏸️ CSV import deferred
- `AuthType` enum values: **`OAUTH_CREDENTIALS`** (standard Hevy login — no PRO subscription needed), **`PRO_API_KEY`**, and **`CSV_IMPORT`** (backend enum & DB allow it, but parser/upload endpoint is unbuilt).
- `ConnectionStatus` values: `CONNECTED`, `NEEDS_REAUTH`, `DISCONNECTED`.
- Endpoints:
  - `POST /api/v1/connections/hevy` — links account, runs initial auto-sync (non-fatal if upstream fails), and returns **`ConnectionStatusResponse`**:
    `{ status, authType?, lastSyncedAt?, errorMessage? }`.
  - `GET /api/v1/connections/hevy/status` — returns **`ConnectionStatusResponse`**: `{ status, authType?, lastSyncedAt?, errorMessage? }`.
  - `POST /api/v1/connections/hevy/sync` — on-demand sync (`SyncResult`: `{ status, workoutsSynced, lastSyncedAt }`), or `409` if not `CONNECTED`, or `503` `ProblemDetail` if Hevy upstream fails / breaker is open (does not advance `lastSyncedAt`).
  - `DELETE /api/v1/connections/hevy` — revokes stored tokens and marks `DISCONNECTED` (`204 No Content`).
- If the refresh token is revoked, status transitions to `NEEDS_REAUTH` (`errorMessage` populated) and a `SystemAlertEvent` notifies Telegram.
- Secrets are encrypted via shared `AesGcmSecretEncryptor` (AES-256-GCM) and never returned in responses.
- ⏸️ **Deferred scope decision — CSV import:** Only the `CSV_IMPORT` enum value and stub auth strategy exist; there is **no** multipart upload endpoint or CSV parser. Either keep CSV hidden from Epic 6 v1 UI or approve building the importer first.

### 4.3 Telegram and Discord ✅ (backend)
- **Telegram link flow.** `POST /api/v1/connections/telegram/initiate` returns `{ linkUrl, expiresInSeconds }` (`https://t.me/<Bot>?start=<token>`, 10-min Redis TTL). Opening it links the chat (`POST /api/v1/webhooks/telegram` with `X-Telegram-Bot-Api-Secret-Token`). The PWA can poll `GET /api/v1/connections/notifications`.
- **Discord webhook.** `PUT /api/v1/connections/discord` (body `{ "webhookUrl": "..." }`) validates against SSRF/private IPs and `https://discord.com/api/webhooks/...`, stores encrypted, and **`DiscordNotificationAdapter`** delivers workout coaching embeds (6,000-char embed budget) & system alerts outbound when `barbellic.channels.discord.enabled=true`.
- `GET /api/v1/connections/notifications` returns `List<{ channel, connected, enabled, linkedAt }>`. Secrets/webhooks are never returned.
- `DELETE /api/v1/connections/notifications/{channel}` disconnects `TELEGRAM` or `DISCORD` (`204 No Content`).
- **UI needs:** Telegram card (Connect deep link + 10-min countdown + polling, connected badge, disconnect). Discord card (`PUT /api/v1/connections/discord` webhook input, validation feedback, "Encrypted & write-only" state, remove).

### 4.4 Progression engine & Read APIs ✅ (backend)
- **e1RM:** Brzycki formula `weight * 36 / (37 - reps)` for working (`!WARMUP`) sets with `1 <= reps <= 12`.
- **Trend enum (`TrendStatus`):** `GAINING`, `PLATEAU`, `DECLINING`, **`INSUFFICIENT`** (note: `AcwrZone` uses `INSUFFICIENT_DATA`, `UNDERTRAINED`, `SWEET_SPOT`, `CAUTION`, `DANGER`).
- **ACWR:** Acute (7-day) divided by chronic weekly average (28-day), computed strictly from **clean (`is_anomaly = false`) non-warmup volume**.
- **Endpoints:**
  - `GET /api/v1/progression/dashboard` -> `DashboardResponse` (5-min Redis cache, evicted after commit on ingest or anomaly toggle):
    `{ totalVolumeLast30DaysKg, workoutsCompletedLast30Days, acwr, trackedExercises[], recentWorkouts[] }`
  - `GET /api/v1/progression/workouts?page=0&size=20&hasAnomalies={true|false}` -> `WorkoutListPageResponse` (`items[]`, `page`, `size`, `totalElements`, `totalPages`, `hasNext`)
  - `GET /api/v1/progression/workouts/{workoutId}` -> `WorkoutDetailResponse` (`workoutId`, `hevyWorkoutId`, `title`, `startedAt`, `endedAt?`, `totalVolumeKg`, `hasAnomalies`, `exercises[]` with nested `sets[]` containing `setId`, `exerciseId`, `exerciseTitle`, `exerciseIndex`, `setIndex`, `setType`, `weightKg`, `reps`, `rpe`, `durationSec`, `distanceMeters`, `calculatedE1rm`, `isAnomaly`)
  - `GET /api/v1/progression/exercises/{exerciseId}?limit=50` -> `ExerciseDetailResponse` (`exerciseId`, `exerciseTitle`, `bestE1rmKg?`, `trend`, `suggestedNextWeightKg?`, `updatedAt?`, `sessions[]`, `flaggedSessions[]`)
  - `GET /api/v1/progression/volume/weekly?weeks=12` -> `List<WeeklyVolumePoint>` (`{ weekStart, totalVolumeKg, workoutCount }`, Monday UTC buckets, zero-filled)
  - `GET /api/v1/progression/body-measurements?days=90` -> `List<BodyMeasurementResponse>` (`{ id, takenAt, weightKg?, bodyFat?, notes?, createdAt }`, oldest -> newest)
  - `POST /api/v1/progression/body-measurements` (`CreateBodyMeasurementRequest`: `{ takenAt?, weightKg?, bodyFat?, notes? }`) -> `201 Created` (`weightKg` in `(0, 500]`, `bodyFat` in `(0, 75]`, at least one required)
  - `DELETE /api/v1/progression/body-measurements/{measurementId}` -> `204 No Content` (`404` cross-tenant)

### 4.5 Statistical outlier ("anomaly") guardrail ✅ (backend)
- **Rule:** Evaluates **all exercises (equipment-agnostic)** when an exercise has at least 4 clean baseline sessions. If the session's top working e1RM deviates by more than **25%** (`±25%`) from the median of the previous 4 clean sessions, non-warmup sets for that exercise in that workout are flagged (`is_anomaly = true`) unless previously overridden as `CONFIRMED_REAL`.
- **Clean metrics exclusion:** Flagged sets (`is_anomaly = true`) are excluded from `workouts.total_volume_kg`, ACWR ratios, exercise progression trends, best e1RM, and PR detection. Toggling anomaly state immediately recalculates clean workout volume, updates `WorkoutAnomalyOverride`, recomputes `ExerciseProgressionState`, and evicts `cache:dashboard:{userId}`.
- **Resolution paths:**
  - **Telegram inline buttons:** `[🏢 Different Machine / Gym]` (`CONFIRMED_ANOMALY`) / `[😓 Fatigued / Real Weight]` (`CONFIRMED_REAL`) publish `AnomalyFeedbackEvent` -> `AnomalyFeedbackConsumer` updates Postgres & evicts cache, while also logging an athlete context note.
  - **PWA 1-click toggle:** `PATCH /api/v1/progression/workouts/{workoutId}/exercises/{exerciseId}/anomaly` (body `{ "anomaly": true|false }`, `204 No Content`). Legacy alias `PATCH /api/v1/progression/sets/{setId}/anomaly` remains supported and resolves to the enclosing workout+exercise.
- **UI framing:** Because outlier detection applies across all exercise types without machine/cable metadata, show exercise-level outlier badges clearly on workout/exercise cards with 1-click toggle and optimistic feedback.

### 4.6 Deferred UI Features ⏸️ (Scope Decision Box — NOT built in backend)
Do **not** build live API bindings for these three backlog ideas in Epic 6 v1 unless backend support is explicitly greenlit:
1. **Muscle-group radar chart:** Hevy `/v1/workouts` payloads do not provide `muscle_group` metadata and `exercise_templates` has no muscle column yet. Keep off Dashboard v1 or show a scoped placeholder only if planned.
2. **CSV import page:** `CSV_IMPORT` is a backend enum/strategy stub only (no upload/parser endpoint). Hide from onboarding v1 unless prioritized.
3. **Routine push-back (`POST /api/v1/progression/routines/{id}/apply-progression`):** Not built (`PUT /v1/routines/{id}` is Hevy PRO-only and carries destructive overwrite risk). Surface `suggestedNextWeightKg` as a clear read-only recommendation chip in workout/exercise views instead.

### 4.7 AI coach ✅ (backend)
- **Providers:** `OLLAMA`, `GROQ`, `OPENAI`, `GEMINI`, `PROMPT_PACK_ONLY` (all live providers call OpenAI-compatible endpoints via `spring-ai-openai` with base-URL overrides; default Gemini model is `gemini-3.5-flash-lite`).
- **Graceful fallback & circuit breaker:** When unconfigured, API key is blank, or the `llmApi` Resilience4j breaker trips/is open, `CoachPipelineService` falls back cleanly to `PROMPT_PACK_ONLY` (`fallbackUsed=true`, `fallbackReason` saved) instead of dead-lettering the Kafka consumer.
- **Volume trends in Prompt Pack:** `VolumeTrendSummary` buckets 7-day vs 28-day volume using `workoutStartedAt` (never `generatedAt`), keeping historical backfills accurate.
- **Endpoints:**
  - `GET /api/v1/coach/status` -> `{ provider, aiEnabled, modelName }`
  - `GET /api/v1/coach/workouts/{workoutId}/report` -> Markdown coaching report, provider, fallback flags, metrics snapshot
  - `GET /api/v1/coach/workouts/{workoutId}/prompt-pack` -> Markdown Prompt Pack + `estimatedPromptTokens`
  - `GET /api/v1/coach/context?days=14` & `POST /api/v1/coach/context` (`{ text, relatedWorkoutId? }`) -> extracted `sleepHours`, fatigue, `painLocations`
  - `GET/PUT/DELETE /api/v1/admin/coach/settings` (`ROLE_ADMIN` only; write-only encrypted key; `DELETE` reverts to env defaults)

---

## 5. Screens to design (scoped to built backend APIs)

| # | Screen | Purpose | Key data / actions |
|---|---|---|---|
| 1 | Register / Login | Native Barbellic account | Email, password, display name; RFC 7807 error display including `403` registration-disabled |
| 2 | Onboarding (empty state) | New user with zero connections | Connect Hevy (`OAUTH_CREDENTIALS` or `PRO_API_KEY`), then optionally Telegram, Discord webhook, or Admin AI |
| 3 | **Dashboard** | Home | 30-day clean volume & workout count, ACWR gauge, `GET /volume/weekly` bar/area chart, `GET /body-measurements` weight & body-fat chart + quick entry, tracked exercises with trend badges & best e1RM, recent workouts with outlier flag |
| 4 | Workouts list | Browse full history | Paginated `GET /progression/workouts` with "Anomalies only" filter toggle |
| 5 | **Workout detail / coach drawer** | Post-workout review | `GET /progression/workouts/{workoutId}` grouped exercises/sets + 1-click exercise outlier toggle (`PATCH .../exercises/{exerciseId}/anomaly`), read-only `suggestedNextWeightKg`, rendered AI report or "Copy Prompt Pack" button, context note input |
| 6 | Exercise detail | Per-exercise progression | `GET /progression/exercises/{exerciseId}` chronological e1RM chart (highlighting flagged sessions), trend badge, best e1RM, suggested weight, flagged-session list |
| 7 | **Settings -> Connections** | Manage integrations | Hevy (`status`, `authType`, `lastSyncedAt`, `errorMessage`, Sync Now, Re-auth, Disconnect), Telegram (deep link + poll), Discord webhook (`PUT /api/v1/connections/discord`), AI status |
| 8 | Admin -> AI Coach settings | Global LLM config (`ROLE_ADMIN`) | Provider select, model, write-only key, revert-to-env reset (`DELETE`) |

*(Deferred/removed from v1 IA: CSV import upload screen, Dashboard muscle-group radar widget, Apply-to-Hevy routine button.)*

---

## 6. Key UX requirements and edge cases

- **PWA & CSRF:** `bb_access_token` / `bb_refresh_token` are `HttpOnly` (unavailable to JS). Every fetch wrapper must include `credentials: 'include'` and forward the `XSRF-TOKEN` cookie value in the `X-XSRF-TOKEN` header on `POST`/`PUT`/`PATCH`/`DELETE` requests (bootstrap `XSRF-TOKEN` on app boot via `GET /api/v1/auth/me`).
- **Errors:** Parse `application/problem+json` (`detail`, `title`, `status`) uniformly across all forms and toast banners.
- **Empty & degraded states:** No Hevy yet, `NEEDS_REAUTH` (`errorMessage` inline banner), Hevy upstream outage (`503`), fewer than 5 sessions (`TrendStatus.INSUFFICIENT`), `AcwrZone.INSUFFICIENT_DATA`, `PROMPT_PACK_ONLY` mode, report not generated yet (`404` on `/report` while async Kafka pipeline finishes).
- **Status color language:** `GAINING` green, `PLATEAU` amber, `DECLINING` red, `INSUFFICIENT` slate/gray. ACWR gauge: `SWEET_SPOT` green, `UNDERTRAINED` blue/slate, `CAUTION` amber, `DANGER` red, `INSUFFICIENT_DATA` gray. Never rely on color alone for accessibility.
- **Units:** Backend persists weights in `kg`. Any `kg`/`lb` toggle in Epic 6 is a client-side display concern (except remember to convert user-entered inputs before sending kg to `/body-measurements` if supported).
- **Privacy tone:** Self-hosted. Highlight that credentials, LLM keys, and Discord webhooks are AES-256-GCM encrypted and write-only.

---

## 7. Tech constraints for the frontend

- Next.js (App Router) + TypeScript + Tailwind CSS, installable PWA. Lives in `frontend/`.
- Backend stack: **Spring Boot 4.2.0**, **Java 25 LTS**, **Spring Security 7**, **Jackson 3**, **Spring Modulith 2.1.1**.
- All API calls target `/api/v1/*` with cookie auth + `X-XSRF-TOKEN` CSRF header.
- No WebSocket/SSE push channel exists; use short polling/refetch for Telegram link completion and on-demand sync/coach status.

---

## 8. API summary (current verified backend)

| Method & path | Purpose |
|---|---|
| `POST /api/v1/auth/{register,login,refresh,logout}` | Session & cookie lifecycle (CSRF required on `refresh`, `logout`) |
| `GET /api/v1/auth/me` | Current user (`{ userId, email, role }`) + issues `XSRF-TOKEN` |
| `GET /api/v1/connections/hevy/status`, `POST/DELETE /api/v1/connections/hevy`, `POST /api/v1/connections/hevy/sync` | Hevy link (`{ status, authType, lastSyncedAt, errorMessage }`), sync, disconnect |
| `POST /api/v1/connections/telegram/initiate` | Telegram deep link (`{ linkUrl, expiresInSeconds }`) |
| `GET /api/v1/connections/notifications`, `PUT /api/v1/connections/discord`, `DELETE /api/v1/connections/notifications/{channel}` | Messaging channel connections |
| `GET /api/v1/progression/dashboard` | KPI summary + ACWR + tracked exercises + recent workouts |
| `GET /api/v1/progression/workouts`, `GET /api/v1/progression/workouts/{workoutId}` | Paginated workout history + full exercise/set breakdown |
| `GET /api/v1/progression/exercises/{exerciseId}` | Exercise e1RM time series, trend, suggested weight & flagged sessions |
| `GET /api/v1/progression/volume/weekly` | Zero-filled weekly clean volume & workout count series |
| `GET/POST /api/v1/progression/body-measurements`, `DELETE /api/v1/progression/body-measurements/{measurementId}` | Body weight & body fat % tracking |
| `PATCH /api/v1/progression/workouts/{workoutId}/exercises/{exerciseId}/anomaly` | 1-tap exercise-in-workout outlier toggle (`{ "anomaly": boolean }`) |
| `PATCH /api/v1/progression/sets/{setId}/anomaly` | Legacy set-resolved alias for toggling enclosing workout exercise anomaly |
| `GET /api/v1/coach/status` | AI provider & enabled state |
| `GET /api/v1/coach/workouts/{workoutId}/report`, `.../prompt-pack` | Coaching report & portable Prompt Pack |
| `GET/POST /api/v1/coach/context` | Athlete subjective notes |
| `GET/PUT/DELETE /api/v1/admin/coach/settings` | Admin AI config (`ROLE_ADMIN`) |
| `POST /api/v1/webhooks/telegram` | Telegram bot webhook (`X-Telegram-Bot-Api-Secret-Token`, server-to-server) |
