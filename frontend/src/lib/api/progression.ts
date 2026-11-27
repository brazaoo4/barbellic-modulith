import { api } from "./client";
import type { BodyMeasurementResponse, CreateBodyMeasurementRequest, DashboardResponse, ExerciseDetailResponse, WeeklyVolumePoint, WorkoutDetailResponse, WorkoutListPageResponse } from "./types";

const root = "/progression";
export const getDashboard = () => api<DashboardResponse>(`${root}/dashboard`);
export const getWeeklyVolume = (weeks = 12) => api<WeeklyVolumePoint[]>(`${root}/volume/weekly?weeks=${weeks}`);
export const listMeasurements = (days = 90) => api<BodyMeasurementResponse[]>(`${root}/body-measurements?days=${days}`);
export const createMeasurement = (body: CreateBodyMeasurementRequest) => api<BodyMeasurementResponse>(`${root}/body-measurements`, { method: "POST", body });
export const deleteMeasurement = (id: string) => api<void>(`${root}/body-measurements/${encodeURIComponent(id)}`, { method: "DELETE" });
export function listWorkouts(page = 0, size = 20, hasAnomalies?: boolean) {
  const query = new URLSearchParams({ page: String(page), size: String(size) });
  if (hasAnomalies !== undefined) query.set("hasAnomalies", String(hasAnomalies));
  return api<WorkoutListPageResponse>(`${root}/workouts?${query}`);
}
export const getWorkout = (id: string) => api<WorkoutDetailResponse>(`${root}/workouts/${encodeURIComponent(id)}`);
export const getExercise = (id: string, limit = 50) => api<ExerciseDetailResponse>(`${root}/exercises/${encodeURIComponent(id)}?limit=${limit}`);
export const setExerciseUnilateral = (exerciseId: string, unilateral: boolean, limit = 50) =>
  api<ExerciseDetailResponse>(`${root}/exercises/${encodeURIComponent(exerciseId)}/unilateral?limit=${limit}`, {
    method: "PATCH",
    body: { unilateral },
  });
export const setAnomaly = (workoutId: string, exerciseId: string, anomaly: boolean) =>
  api<void>(`${root}/workouts/${encodeURIComponent(workoutId)}/exercises/${encodeURIComponent(exerciseId)}/anomaly`, { method: "PATCH", body: { anomaly } });
