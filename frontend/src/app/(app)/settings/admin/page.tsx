"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { ArrowLeft } from "lucide-react";
import { SecretField } from "@/components/auth/SecretField";
import { ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";
import { ModalDialog } from "@/components/ui/ModalDialog";
import { useToast } from "@/components/ui/ToastProvider";
import { getAdminSettings, resetAdminSettings, updateAdminSettings } from "@/lib/api/coach";
import type { AdminCoachSettingsResponse, AiProviderType } from "@/lib/api/types";
import { useAction } from "@/lib/useAction";
import { useResource } from "@/lib/useResource";
import { useAuth } from "@/providers/AuthProvider";

const models: Record<AiProviderType, string> = { PROMPT_PACK_ONLY: "", GEMINI: "gemini-3.5-flash-lite", OPENAI: "gpt-4o-mini", GROQ: "llama-3.3-70b-versatile", OLLAMA: "llama3.2" };
const names: Record<AiProviderType, string> = { PROMPT_PACK_ONLY: "Prompt Pack only", GEMINI: "Gemini", OPENAI: "OpenAI", GROQ: "Groq", OLLAMA: "Ollama" };

function SettingsForm({ saved, reload }: { saved: AdminCoachSettingsResponse; reload: () => void }) {
  const [provider, setProvider] = useState(saved.provider);
  const [confirm, setConfirm] = useState(false);
  const { run, busy, error, setError } = useAction();
  const toast = useToast();
  function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    void run(async () => {
      await updateAdminSettings({ provider, modelName: data.get("model")?.toString().trim() || undefined, apiKey: data.get("key")?.toString().trim() || undefined });
      form.reset(); reload(); toast("Coach settings saved.");
    });
  }
  const sameProvider = provider === saved.provider;
  return <GlassCard className="stack"><div className="spread"><h2>AI provider</h2><span className="chip">{saved.source === "ENV_DEFAULT" ? "Server .env default" : "Admin override"}</span></div>
    <p className="muted">Applies to new workouts and on-demand AI reviews across this server.</p>
    <form className="stack" onSubmit={submit}><div className="field"><label htmlFor="provider">Provider</label>
      <select id="provider" value={provider} onChange={(e) => setProvider(e.target.value as AiProviderType)}>
        {Object.entries(names).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></div>
      {provider !== "PROMPT_PACK_ONLY" && <div className="field" key={`model-${provider}`}><label htmlFor="model">Model</label>
        <input id="model" name="model" defaultValue={sameProvider ? saved.modelName ?? "" : ""} placeholder={models[provider]} maxLength={100} autoCapitalize="none" spellCheck={false} /></div>}
      {provider !== "PROMPT_PACK_ONLY" && provider !== "OLLAMA" && <SecretField key={provider} name="key" label="API key" required={false}
        placeholder={sameProvider && saved.hasApiKey ? "Leave blank to keep the stored key" : "Enter a provider key"} />}
      <p className="small muted">{saved.hasApiKey ? "An API key is stored. It is write-only." : "No API key stored in the current settings."}</p>
      {error && !confirm && <p role="alert" className="notice">{error}</p>}
      <button className="button primary justify-self-start" disabled={busy}>Save settings</button>
    </form>
    <div className="list-row"><button className="button" disabled={busy || saved.source === "ENV_DEFAULT"} onClick={() => { setError(""); setConfirm(true); }}>Reset to server defaults</button></div>
    <ModalDialog title="Reset AI settings?" open={confirm} onClose={() => setConfirm(false)}><div className="stack">
      <p>This removes the admin override, including its stored key, and restores your server configuration.</p>
      {error && <p className="notice" role="alert">{error}</p>}
      <div className="row-wrap"><button className="button" onClick={() => setConfirm(false)}>Cancel</button>
        <button className="button primary" disabled={busy} onClick={() => run(async () => { await resetAdminSettings(); setConfirm(false); reload(); toast("Server defaults restored."); })}>Confirm reset</button></div></div></ModalDialog>
  </GlassCard>;
}
function AdminSettings() {
  const settings = useResource(getAdminSettings);
  return <div className="stack narrow-page"><header className="row"><Link className="icon-button" href="/settings" aria-label="Back to settings"><ArrowLeft size={18} /></Link>
    <div className="page-head"><span className="eyebrow">Server administration</span><h1>Admin AI settings</h1></div></header>
    {settings.error ? <ErrorCard error={settings.error} retry={settings.reload} /> : !settings.data ? <LoadingCard /> :
      <SettingsForm key={`${settings.data.source}-${settings.data.updatedAt}`} saved={settings.data} reload={settings.reload} />}</div>;
}
export default function AdminPage() {
  const { user } = useAuth();
  const router = useRouter();
  const admin = user?.role === "ROLE_ADMIN";
  useEffect(() => { if (!admin) router.replace("/settings"); }, [admin, router]);
  return admin ? <AdminSettings /> : null;
}
