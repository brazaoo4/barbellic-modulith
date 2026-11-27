export type Role = "ROLE_USER" | "ROLE_ADMIN";
export type AuthType = "OAUTH_CREDENTIALS" | "PRO_API_KEY" | "CSV_IMPORT";
export type HevyConnectionStatus = "CONNECTED" | "NEEDS_REAUTH" | "DISCONNECTED";
export type NotificationChannel = "TELEGRAM" | "DISCORD" | "WEB_PUSH";
export type TrendStatus = "GAINING" | "PLATEAU" | "DECLINING" | "INSUFFICIENT";
export type AcwrZone = "INSUFFICIENT_DATA" | "UNDERTRAINED" | "SWEET_SPOT" | "CAUTION" | "DANGER";
export type AnomalyResolution = "CONFIRMED_REAL" | "CONFIRMED_ANOMALY";
export type SetType = "WARMUP" | "NORMAL" | "FAILURE" | "DROPSET" | "UNKNOWN";
export type AiProviderType = "OLLAMA" | "GROQ" | "OPENAI" | "GEMINI" | "PROMPT_PACK_ONLY";
export type SettingsSource = "ENV_DEFAULT" | "ADMIN_UI_OVERRIDE";
export type ReplyChannel = "TELEGRAM" | "DISCORD" | "PWA";

export interface ProblemDetail { type?: string; title?: string; status: number; detail?: string; path?: string }
export interface AuthUserResponse { id: string; email: string; displayName: string; role: Role }
export interface AuthenticatedUser { userId: string; email: string; role: Role }
export interface HevyConnectionStatusResponse {
  status: HevyConnectionStatus; authType: AuthType | null; lastSyncedAt: string | null; errorMessage: string | null;
}
export interface SyncResult { status: string; workoutsSynced: number; lastSyncedAt: string | null }
export interface TelegramInitiateResponse { linkUrl: string; expiresInSeconds: number }
export interface NotificationConnectionStatus { channel: NotificationChannel; connected: boolean; enabled: boolean; linkedAt: string }
export interface AcwrResult { acuteLoad: number; chronicWeeklyLoad: number; ratio: number; zone: AcwrZone }
export interface ExerciseProgressionSummary {
  exerciseId: string; exerciseTitle: string; bestE1rmKg: number | null; trend: TrendStatus;
  suggestedNextWeightKg: number | null; lastTopWeightKg?: number | null; lastTopReps?: number | null; unilateral?: boolean; updatedAt: string;
}
export interface RecentWorkoutSummary {
  workoutId: string; title: string; startedAt: string; volumeKg: number; totalSets: number; hasAnomalies: boolean;
}
export interface DashboardResponse {
  totalVolumeLast30DaysKg: number; workoutsCompletedLast30Days: number; acwr: AcwrResult;
  trackedExercises: ExerciseProgressionSummary[]; recentWorkouts: RecentWorkoutSummary[];
}
export interface WorkoutSummaryItem {
  workoutId: string; title: string; startedAt: string; endedAt: string | null; totalVolumeKg: number;
  totalSets: number; exerciseCount: number; hasAnomalies: boolean;
}
export interface WorkoutListPageResponse {
  items: WorkoutSummaryItem[]; page: number; size: number; totalElements: number; totalPages: number; hasNext: boolean;
}
export interface WorkoutSetDetail {
  setId: string; exerciseId: string; exerciseTitle: string; exerciseIndex: number; setIndex: number; setType: SetType;
  weightKg: number | null; reps: number | null; rpe: number | null; durationSec: number | null;
  distanceMeters: number | null; calculatedE1rm: number | null; isAnomaly: boolean;
}
export interface WorkoutExerciseDetail {
  exerciseId: string; exerciseTitle: string; exerciseIndex: number;
  muscleGroup?: string | null; equipmentCategory?: string | null;
  exerciseNotes?: string | null; supersetId?: number | null; restSeconds?: number | null;
  hasAnomalies: boolean; overrideResolution: AnomalyResolution | null;
  suggestedNextWeightKg?: number | null; trend?: TrendStatus | null; unilateral?: boolean;
  sets: WorkoutSetDetail[];
}
export interface WorkoutDetailResponse {
  workoutId: string; hevyWorkoutId: string; title: string; description?: string | null;
  startedAt: string; endedAt: string | null;
  totalVolumeKg: number; hasAnomalies: boolean; exercises: WorkoutExerciseDetail[];
}
export interface ExerciseSessionPoint {
  workoutId: string; workoutTitle: string; startedAt: string; bestE1rmKg: number | null;
  topWeightKg: number | null; topReps: number | null; exerciseVolumeKg: number;
  anomalous: boolean; overrideResolution: AnomalyResolution | null;
}
export interface ExerciseDetailResponse {
  exerciseId: string; exerciseTitle: string; unilateral?: boolean; bestE1rmKg: number | null; trend: TrendStatus;
  suggestedNextWeightKg: number | null; updatedAt: string | null; sessions: ExerciseSessionPoint[]; flaggedSessions: ExerciseSessionPoint[];
}
export interface WeeklyVolumePoint { weekStart: string; totalVolumeKg: number; workoutCount: number }
export interface BodyMeasurementResponse {
  id: string; takenAt: string; weightKg: number | null; bodyFat: number | null; notes: string | null; createdAt: string;
}
export interface CreateBodyMeasurementRequest {
  takenAt: string; weightKg?: number | null; bodyFat?: number | null; notes?: string | null;
}
export interface CoachStatusResponse { provider: AiProviderType; aiEnabled: boolean; modelName: string | null }
export interface ChatMessageResponse { role: "user" | "assistant"; content: string; createdAt: string }
export interface CoachingReportResponse {
  reportId: string; workoutId: string; modelProvider: AiProviderType; fallbackUsed: boolean; fallbackReason: string | null;
  analysisMarkdown: string | null; portablePromptPackMarkdown: string; estimatedPromptTokens: number; generatedAt: string;
  conversation?: ChatMessageResponse[];
}
export interface PromptPackResponse { workoutId: string; markdown: string; estimatedTokens: number; generatedAt: string }
export interface AthleteContextNoteResponse {
  id: string | null; relatedWorkoutId: string | null; sourceChannel: ReplyChannel; rawText: string;
  extractedSleepHours: number | null; fatigueScore: number | null; painLocations: string[]; createdAt: string;
}
export interface AdminCoachSettingsResponse {
  provider: AiProviderType; modelName: string | null; hasApiKey: boolean; source: SettingsSource; updatedAt: string | null;
}
