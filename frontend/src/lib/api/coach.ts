import { api } from "./client";
import type { AdminCoachSettingsResponse, AiProviderType, AthleteContextNoteResponse, CoachingReportResponse, CoachStatusResponse, PromptPackResponse } from "./types";

export const getCoachStatus = () => api<CoachStatusResponse>("/coach/status");
export const getWorkoutReport = (id: string) => api<CoachingReportResponse>(`/coach/workouts/${encodeURIComponent(id)}/report`);
export const generateWorkoutReview = (id: string) => api<CoachingReportResponse>(`/coach/workouts/${encodeURIComponent(id)}/review`, { method: "POST" });
export const sendWorkoutCoachChat = (id: string, message: string) =>
  api<CoachingReportResponse>(`/coach/workouts/${encodeURIComponent(id)}/chat`, { method: "POST", body: { message } });
export const clearWorkoutCoachChat = (id: string) =>
  api<void>(`/coach/workouts/${encodeURIComponent(id)}/chat`, { method: "DELETE" });
export const getPromptPack = (id: string) => api<PromptPackResponse>(`/coach/workouts/${encodeURIComponent(id)}/prompt-pack`);
export const listContextNotes = (days = 14) => api<AthleteContextNoteResponse[]>(`/coach/context?days=${days}`);
export const createContextNote = (text: string, relatedWorkoutId?: string) =>
  api<AthleteContextNoteResponse>("/coach/context", { method: "POST", body: { text, relatedWorkoutId } });
const settings = "/admin/coach/settings";
export const getAdminSettings = () => api<AdminCoachSettingsResponse>(settings);
export const updateAdminSettings = (body: { provider: AiProviderType; modelName?: string; apiKey?: string }) =>
  api<AdminCoachSettingsResponse>(settings, { method: "PUT", body });
export const resetAdminSettings = () => api<void>(settings, { method: "DELETE" });
