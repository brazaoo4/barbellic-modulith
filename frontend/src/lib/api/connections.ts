import { api } from "./client";
import type { HevyConnectionStatusResponse, NotificationConnectionStatus, SyncResult, TelegramInitiateResponse } from "./types";

const root = "/connections";
type HevyCredentials = { authType: "OAUTH_CREDENTIALS"; email: string; password: string } | { authType: "PRO_API_KEY"; apiKey: string };
export const getHevyStatus = () => api<HevyConnectionStatusResponse>(`${root}/hevy/status`);
export const linkHevy = (body: HevyCredentials) => api<HevyConnectionStatusResponse>(`${root}/hevy`, { method: "POST", body });
export const syncHevy = () => api<SyncResult>(`${root}/hevy/sync`, { method: "POST" });
export const unlinkHevy = () => api<void>(`${root}/hevy`, { method: "DELETE" });
export const listNotifications = () => api<NotificationConnectionStatus[]>(`${root}/notifications`);
export const initiateTelegram = () => api<TelegramInitiateResponse>(`${root}/telegram/initiate`, { method: "POST" });
export const connectDiscord = (webhookUrl: string) => api<NotificationConnectionStatus>(`${root}/discord`, { method: "PUT", body: { webhookUrl } });
export const disconnectChannel = (channel: "telegram" | "discord") => api<void>(`${root}/notifications/${channel}`, { method: "DELETE" });
