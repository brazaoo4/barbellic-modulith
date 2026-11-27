import type { BrowserContext, Route } from "@playwright/test";
import type {
  AdminCoachSettingsResponse, AthleteContextNoteResponse, AuthenticatedUser, BodyMeasurementResponse, CoachingReportResponse, DashboardResponse,
  ExerciseDetailResponse, HevyConnectionStatusResponse, NotificationConnectionStatus, WeeklyVolumePoint, WorkoutDetailResponse, WorkoutSetDetail, WorkoutSummaryItem,
} from "../../src/lib/api/types";

export const workoutId = "70000000-0000-4000-8000-000000000001";
export const exerciseId = "80000000-0000-4000-8000-000000000001";
const squatId = "80000000-0000-4000-8000-000000000002";
const date = "2026-11-24T09:00:00Z";
const csrf = "journal-csrf";
const baseAdmin: AdminCoachSettingsResponse = { provider: "PROMPT_PACK_ONLY", modelName: null, hasApiKey: false, source: "ENV_DEFAULT", updatedAt: null };

function fixtures() {
  const user: AuthenticatedUser = { userId: "10000000-0000-4000-8000-000000000001", email: "lifter@example.com", role: "ROLE_USER" };
  const history: WorkoutSummaryItem[] = Array.from({ length: 21 }, (_, i) => ({
    workoutId: i === 0 ? workoutId : `70000000-0000-4000-8000-${String(i + 1).padStart(12, "0")}`,
    title: ["Upper Push", "Lower Strength", "Pull Session"][i % 3], startedAt: new Date(Date.parse(date) - i * 86400000).toISOString(),
    endedAt: new Date(Date.parse(date) - i * 86400000 + 49 * 60000).toISOString(),
    totalVolumeKg: i === 0 ? 0 : 3120, totalSets: 8, exerciseCount: 3, hasAnomalies: i === 0,
  }));
  const dashboard: DashboardResponse = {
    totalVolumeLast30DaysKg: 33400, workoutsCompletedLast30Days: 12, acwr: { acuteLoad: 8050, chronicWeeklyLoad: 7000, ratio: 1.15, zone: "SWEET_SPOT" },
    trackedExercises: [
      { exerciseId, exerciseTitle: "Barbell Bench Press", trend: "GAINING", bestE1rmKg: 113, suggestedNextWeightKg: 102.5, lastTopWeightKg: 100, lastTopReps: 5, unilateral: false, updatedAt: date },
      { exerciseId: squatId, exerciseTitle: "Back Squat", trend: "PLATEAU", bestE1rmKg: 152, suggestedNextWeightKg: 132.5, lastTopWeightKg: 130, lastTopReps: 5, updatedAt: date },
      { exerciseId: "80000000-0000-4000-8000-000000000003", exerciseTitle: "Romanian Deadlift", trend: "GAINING", bestE1rmKg: 145, suggestedNextWeightKg: 122.5, lastTopWeightKg: 120, lastTopReps: 6, updatedAt: date },
      { exerciseId: "80000000-0000-4000-8000-000000000004", exerciseTitle: "Overhead Press", trend: "PLATEAU", bestE1rmKg: 72.5, suggestedNextWeightKg: 60, lastTopWeightKg: 60, lastTopReps: 6, updatedAt: date },
      { exerciseId: "80000000-0000-4000-8000-000000000005", exerciseTitle: "Barbell Row", trend: "GAINING", bestE1rmKg: 108, suggestedNextWeightKg: 92.5, lastTopWeightKg: 90, lastTopReps: 8, updatedAt: date },
      { exerciseId: "80000000-0000-4000-8000-000000000006", exerciseTitle: "Lat Pulldown", trend: "GAINING", bestE1rmKg: 95, suggestedNextWeightKg: 77.5, lastTopWeightKg: 75, lastTopReps: 10, updatedAt: date },
      { exerciseId: "80000000-0000-4000-8000-000000000007", exerciseTitle: "Leg Press", trend: "GAINING", bestE1rmKg: 240, suggestedNextWeightKg: 205, lastTopWeightKg: 200, lastTopReps: 8, updatedAt: date },
      { exerciseId: "80000000-0000-4000-8000-000000000008", exerciseTitle: "Incline Dumbbell Curl", trend: "INSUFFICIENT", bestE1rmKg: 24, suggestedNextWeightKg: 18, lastTopWeightKg: 18, lastTopReps: 10, updatedAt: date },
    ],
    recentWorkouts: history.slice(0, 3).map((w) => ({ workoutId: w.workoutId, title: w.title, startedAt: w.startedAt, totalSets: w.totalSets, volumeKg: w.totalVolumeKg, hasAnomalies: w.hasAnomalies })),
  };
  const set: WorkoutSetDetail = {
    setId: "set-1", exerciseId, exerciseTitle: "Barbell Bench Press", exerciseIndex: 0, setIndex: 0, setType: "NORMAL",
    weightKg: 100, reps: 5, rpe: null, durationSec: null, distanceMeters: null, calculatedE1rm: 113, isAnomaly: true,
  };
  const detail: WorkoutDetailResponse = {
    workoutId, hevyWorkoutId: "hevy-1", title: "Upper Push", startedAt: date, endedAt: history[0].endedAt, totalVolumeKg: 0, hasAnomalies: true,
    exercises: [
      { exerciseId, exerciseTitle: set.exerciseTitle, exerciseIndex: 0, hasAnomalies: true, overrideResolution: null, suggestedNextWeightKg: 102.5, trend: "GAINING", unilateral: false, sets: [
        { ...set, setId: "warmup", setType: "WARMUP", weightKg: 40, calculatedE1rm: null, isAnomaly: false }, { ...set, setIndex: 1 },
      ] },
      { exerciseId, exerciseTitle: set.exerciseTitle, exerciseIndex: 1, hasAnomalies: true, overrideResolution: null, suggestedNextWeightKg: 102.5, trend: "GAINING", unilateral: false, sets: [{ ...set, setId: "set-2", exerciseIndex: 1 }] },
      { exerciseId: squatId, exerciseTitle: "Sled push", exerciseIndex: 2, hasAnomalies: false, overrideResolution: null, sets: [
        { ...set, setId: "timed", exerciseId: squatId, exerciseTitle: "Sled push", exerciseIndex: 2, weightKg: null, reps: null, isAnomaly: false, durationSec: 60, distanceMeters: 40, calculatedE1rm: null },
      ] },
    ],
  };
  const topWeights = [80, 82.5, 87.5, 87.5, 90, 135, 95, 100];
  const sessions = [90, 95, 101, 100, 103, 152, 109, 113].map((weight, i) => ({
    workoutId: i === 5 ? workoutId : history[i + 1].workoutId, workoutTitle: i === 5 ? "Upper Push" : "Bench session",
    startedAt: new Date(Date.parse(date) - (7 - i) * 6 * 86400000).toISOString(), bestE1rmKg: weight, topWeightKg: topWeights[i], topReps: 5,
    exerciseVolumeKg: 1200 + i * 100, anomalous: i === 5, overrideResolution: null,
  }));
  const exercise: ExerciseDetailResponse = { exerciseId, exerciseTitle: set.exerciseTitle, unilateral: false, bestE1rmKg: 113, trend: "GAINING", suggestedNextWeightKg: 102.5, updatedAt: date, sessions, flaggedSessions: sessions.filter((s) => s.anomalous) };
  const report: CoachingReportResponse = { reportId: "report-1", workoutId, modelProvider: "PROMPT_PACK_ONLY", analysisMarkdown: null, fallbackUsed: false,
    fallbackReason: null, portablePromptPackMarkdown: "# Upper Push\n\nReview my training load and recovery.", estimatedPromptTokens: 830, generatedAt: date };
  const weeks: WeeklyVolumePoint[] = [1300, 1470, 1890, 2010, 1980, 2230, 2480, 2510, 2810, 3010, 3100, 3400].map((volume, i) => ({
    weekStart: new Date(Date.UTC(2026, 8, 7 + i * 7)).toISOString().slice(0, 10), totalVolumeKg: volume, workoutCount: 3,
  }));
  const hevy: HevyConnectionStatusResponse = { status: "CONNECTED", authType: "PRO_API_KEY", lastSyncedAt: new Date(Date.now() - 600000).toISOString(), errorMessage: null };
  const notes: AthleteContextNoteResponse[] = [{ id: "note-1", relatedWorkoutId: workoutId, sourceChannel: "TELEGRAM", rawText: "Slept 7h. Feeling fresh after the rest day.", extractedSleepHours: 7, fatigueScore: null, painLocations: [], createdAt: date }];
  const measurements: BodyMeasurementResponse[] = [{ id: "body-1", takenAt: date, weightKg: 80, bodyFat: 18, notes: "Morning check-in", createdAt: date }];
  return { user, history, dashboard, detail, exercise, report, weeks, hevy, notes, measurements, channels: [] as NotificationConnectionStatus[], admin: { ...baseAdmin } };
}

export async function mockJournal(context: BrowserContext) {
  const state = {
    ...fixtures(), loggedIn: true, expired: false, registrationOff: false, pendingReport: false, telegramOff: false,
    syncOutage: false, patchFailure: false, calls: [] as { path: string; method: string; csrf?: string; body?: Record<string, unknown> }[],
  };
  await context.route("**/api/v1/**", async (route: Route) => {
    const request = route.request(), url = new URL(request.url()), method = request.method();
    const path = url.pathname.replace("/api/v1", "");
    const body = request.postDataJSON() ?? {};
    state.calls.push({ path, method, csrf: request.headers()["x-xsrf-token"], body });
    const json = (data: unknown, status = 200, headers?: Record<string, string>) => route.fulfill({ status, json: data, headers });
    const problem = (status: number, detail: string, slug = "request-error") => json({ type: `https://barbellic.com/errors/${slug}`, status, detail, title: detail, path: url.pathname }, status, { "content-type": "application/problem+json" });
    const empty = (status = 204) => route.fulfill({ status, body: "" });
    if (path === "/auth/me") {
      await context.addCookies([{ name: "XSRF-TOKEN", value: csrf, url: url.origin }]);
      return state.loggedIn && !state.expired ? json(state.user) : problem(401, "Please log in");
    }
    if (path === "/auth/register" || path === "/auth/login") {
      if (path.endsWith("register") && state.registrationOff) return problem(403, "Public registration is disabled.", "registration-disabled");
      state.loggedIn = true; state.expired = false;
      return json({ id: state.user.userId, email: state.user.email, displayName: "Alex", role: state.user.role }, path.endsWith("register") ? 201 : 200);
    }
    if (method !== "GET" && request.headers()["x-xsrf-token"] !== csrf) return problem(403, "Missing CSRF header");
    if (path === "/auth/refresh") {
      if (!state.loggedIn) return problem(401, "Missing refresh token cookie");
      state.expired = false; return empty(200);
    }
    if (!state.loggedIn || state.expired) return problem(401, "Session expired");
    if (path === "/auth/logout") { state.loggedIn = false; return empty(); }
    if (path === "/account/training-data" && method === "DELETE") {
      state.history = [];
      state.dashboard.recentWorkouts = [];
      state.dashboard.trackedExercises = [];
      state.dashboard.workoutsCompletedLast30Days = 0;
      state.hevy.lastSyncedAt = null;
      if (url.searchParams.get("includePersonalLogs") === "true") {
        state.measurements = [];
        state.notes = [];
      }
      return empty();
    }
    if (path === "/progression/dashboard") return json(state.dashboard);
    if (path === "/progression/volume/weekly") {
      const count = Math.max(1, Math.min(52, Number(url.searchParams.get("weeks") ?? 12)));
      if (count <= state.weeks.length) return json(state.weeks.slice(-count));
      const extra = count - state.weeks.length;
      const firstMs = Date.parse(state.weeks[0].weekStart);
      const older: WeeklyVolumePoint[] = Array.from({ length: extra }, (_, i) => ({
        weekStart: new Date(firstMs - (extra - i) * 7 * 86400000).toISOString().slice(0, 10),
        totalVolumeKg: 1200 + (i % 4) * 180,
        workoutCount: 2,
      }));
      return json([...older, ...state.weeks]);
    }
    if (path === "/progression/workouts") {
      const filter = url.searchParams.get("hasAnomalies");
      const list = state.history.filter((w) => filter === null || w.hasAnomalies === (filter === "true"));
      const page = Number(url.searchParams.get("page")), size = Number(url.searchParams.get("size") ?? 20);
      return json({ items: list.slice(page * size, (page + 1) * size), page, size, totalElements: list.length, totalPages: Math.ceil(list.length / size), hasNext: (page + 1) * size < list.length });
    }
    if (path === `/progression/workouts/${workoutId}`) return json(state.detail);
    if (path === `/progression/exercises/${exerciseId}`) return json(state.exercise);
    if (path === `/progression/exercises/${exerciseId}/unilateral` && method === "PATCH") {
      state.exercise.unilateral = Boolean(body.unilateral);
      return json(state.exercise);
    }
    if (path.endsWith("/anomaly") && method === "PATCH") {
      if (state.patchFailure) return problem(409, "The workout changed. Try again.");
      const anomaly = Boolean(body.anomaly);
      for (const block of state.detail.exercises.filter((e) => path.includes(`/exercises/${e.exerciseId}/`))) {
        block.hasAnomalies = anomaly; block.overrideResolution = anomaly ? "CONFIRMED_ANOMALY" : "CONFIRMED_REAL";
        block.sets.forEach((s) => { if (s.setType !== "WARMUP") s.isAnomaly = anomaly; });
      }
      state.detail.totalVolumeKg = anomaly ? 0 : 1000;
      const point = state.exercise.sessions.find((s) => s.workoutId === workoutId)!;
      point.anomalous = anomaly;
      state.exercise.flaggedSessions = state.exercise.sessions.filter((s) => s.anomalous);
      return empty();
    }
    if (path === "/progression/body-measurements") {
      if (method === "GET") return json(state.measurements);
      const entry = { ...body, id: "new-body", createdAt: date } as BodyMeasurementResponse;
      state.measurements.push(entry); return json(entry, 201);
    }
    if (path.startsWith("/progression/body-measurements/") && method === "DELETE") {
      state.measurements = state.measurements.filter((m) => !path.endsWith("/" + m.id)); return empty();
    }
    if (path === "/connections/hevy/status") return json(state.hevy);
    if (path === "/connections/hevy/sync") return state.syncOutage ? problem(503, "Upstream unavailable") : json({ status: "SYNCED", workoutsSynced: 1, lastSyncedAt: date });
    if (path === "/connections/hevy") {
      if (method === "DELETE") { state.hevy.status = "DISCONNECTED"; return empty(); }
      state.hevy.status = "CONNECTED"; state.hevy.authType = body.authType; return json(state.hevy);
    }
    if (path === "/connections/notifications") return json(state.channels);
    if (path === "/connections/telegram/initiate") return state.telegramOff ? problem(503, "Bot disabled") : json({ linkUrl: "https://t.me/barbellic_demo?start=demo", expiresInSeconds: 600 });
    if (path === "/connections/discord") { const row = { channel: "DISCORD", enabled: true, connected: true, linkedAt: date } as const; state.channels.push(row); return json(row); }
    if (path.startsWith("/connections/notifications/")) { state.channels = state.channels.filter((c) => !path.endsWith(c.channel.toLowerCase())); return empty(); }
    if (path === "/coach/status") return json({ provider: state.admin.provider, aiEnabled: state.admin.provider !== "PROMPT_PACK_ONLY", modelName: state.admin.modelName });
    if (path === `/coach/workouts/${workoutId}/review` && method === "POST") {
      if (state.admin.provider === "PROMPT_PACK_ONLY") return problem(409, "AI coaching is currently off.");
      state.report = {
        ...state.report,
        modelProvider: state.admin.provider,
        fallbackUsed: false,
        fallbackReason: null,
        analysisMarkdown:
          "## Session review\n\nStrong push session overall with steady rep speed on your working sets.\n\n- **Barbell Bench Press**: Top work at 100 kg × 5 stayed controlled.\n- **Workload**: Acute load sits cleanly in your sweet spot.\n- **Next target**: Hold 100 kg until you hit 6–8 clean reps before bumping to 102.5 kg.",
        generatedAt: date,
      };
      return json(state.report);
    }
    if (path === `/coach/workouts/${workoutId}/chat`) {
      if (method === "DELETE") {
        state.report = { ...state.report, conversation: [] };
        return empty();
      }
      if (state.admin.provider === "PROMPT_PACK_ONLY") return problem(409, "AI coaching is currently off.");
      const text = String(body.message ?? "").trim();
      const history = state.report.conversation ?? [];
      state.report = {
        ...state.report,
        conversation: [
          ...history,
          { role: "user", content: text, createdAt: date },
          { role: "assistant", content: "Hold 100 kg until you hit 8 clean reps.", createdAt: date },
        ],
        generatedAt: new Date(Date.parse(date) + 1000).toISOString(),
      };
      return json(state.report);
    }
    if (path.endsWith("/report") || path.endsWith("/prompt-pack")) {
      if (state.pendingReport) return problem(404, "Coaching report not found");
      return json(path.endsWith("/report") ? state.report : { workoutId, markdown: state.report.portablePromptPackMarkdown, estimatedTokens: state.report.estimatedPromptTokens, generatedAt: date });
    }
    if (path === "/coach/context") {
      if (method === "GET") return json(state.notes);
      const note: AthleteContextNoteResponse = { id: "note-new", rawText: body.text, relatedWorkoutId: body.relatedWorkoutId ?? null, sourceChannel: "PWA",
        extractedSleepHours: 6.5, fatigueScore: 2, painLocations: ["shoulder"], createdAt: date };
      state.notes.unshift(note); return json(note, 201);
    }
    if (path === "/admin/coach/settings") {
      if (state.user.role !== "ROLE_ADMIN") return problem(403, "Admin access required");
      if (method === "DELETE") { state.admin = { ...baseAdmin }; return empty(); }
      if (method === "PUT") state.admin = { provider: body.provider, modelName: body.modelName ?? null, hasApiKey: Boolean(body.apiKey), source: "ADMIN_UI_OVERRIDE", updatedAt: date };
      return json(state.admin);
    }
    return problem(404, "Entry not found");
  });
  return state;
}
