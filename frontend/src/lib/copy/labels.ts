import type { AcwrZone, AiProviderType, SetType, TrendStatus } from "../api/types";

type Label = { label: string; color: string };
export const ACWR_ZONE_META: Record<AcwrZone, Label> = {
  INSUFFICIENT_DATA: { label: "Building baseline", color: "text-muted" },
  UNDERTRAINED: { label: "Low", color: "text-indigo" },
  SWEET_SPOT: { label: "Sweet Spot", color: "text-emerald" },
  CAUTION: { label: "High", color: "text-amber" },
  DANGER: { label: "Overload", color: "text-crimson" },
};
export const TREND_META: Record<TrendStatus, Label> = {
  GAINING: { label: "Gaining", color: "text-emerald" },
  PLATEAU: { label: "Steady", color: "text-muted" },
  DECLINING: { label: "Slipping", color: "text-amber" },
  INSUFFICIENT: { label: "Need 5+ sessions", color: "text-muted" },
};
export const SET_TYPE_LABELS: Record<SetType, string> = { WARMUP: "Warmup", NORMAL: "Working", FAILURE: "Failure", DROPSET: "Dropset", UNKNOWN: "Other" };
export const PROVIDER_META: Record<AiProviderType, string> = { OLLAMA: "Ollama", OPENAI: "OpenAI", GEMINI: "Gemini", GROQ: "Groq", PROMPT_PACK_ONLY: "Ready to copy" };
