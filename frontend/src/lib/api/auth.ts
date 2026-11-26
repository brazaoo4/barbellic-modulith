import { api } from "./client";
import type { AuthenticatedUser, AuthUserResponse } from "./types";

export const getMe = () => api<AuthenticatedUser>("/auth/me");
export const login = (email: string, password: string) => api<AuthUserResponse>("/auth/login", { method: "POST", body: { email, password } });
export const register = (email: string, displayName: string, password: string) => api<AuthUserResponse>("/auth/register", { method: "POST", body: { email, displayName, password } });
export const logout = () => api<void>("/auth/logout", { method: "POST" });
export const clearTrainingData = (includePersonalLogs = false) =>
  api<void>(`/account/training-data?includePersonalLogs=${includePersonalLogs}`, { method: "DELETE" });
