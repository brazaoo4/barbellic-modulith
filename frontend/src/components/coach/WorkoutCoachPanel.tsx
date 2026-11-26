"use client";

import { useCallback, useState } from "react";
import Markdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { Copy } from "lucide-react";
import { getCoachStatus, getPromptPack, getWorkoutReport } from "@/lib/api/coach";
import { ApiError, errorMessage } from "@/lib/api/problem";
import type { PromptPackResponse } from "@/lib/api/types";
import { PROVIDER_META } from "@/lib/copy/labels";
import { useAction } from "@/lib/useAction";
import { useResource } from "@/lib/useResource";
import { GlassCard } from "@/components/ui/GlassCard";
import { useToast } from "@/components/ui/ToastProvider";
import { ContextComposer } from "./ContextComposer";
import { PromptPackDialog } from "./PromptPackDialog";

export function WorkoutCoachPanel({ workoutId }: { workoutId: string }) {
  const report = useResource(useCallback(() => getWorkoutReport(workoutId), [workoutId]));
  const status = useResource(getCoachStatus);
  const [preview, setPreview] = useState<PromptPackResponse | null>(null);
  const { busy, run, error, setError } = useAction();
  const toast = useToast();
  const preparing = report.error instanceof ApiError && report.error.status === 404;
  const saved = report.data;
  function copy() {
    void run(async () => {
      const pack = await getPromptPack(workoutId);
      try { await navigator.clipboard.writeText(pack.markdown); toast("Prompt Pack copied."); }
      catch { setPreview(pack); }
      if (preparing) report.reload();
    }, (cause) => {
      if (cause instanceof ApiError && cause.status === 404) setError("Your Prompt Pack is still being prepared. Check again shortly.");
      else setError(errorMessage(cause));
    });
  }
  return <aside id="coach-review" className="stack"><GlassCard className="stack">
    <div className="spread"><h2>AI Coach</h2><span className="small font-semibold text-teal">{saved ? PROVIDER_META[saved.modelProvider] : status.data ? PROVIDER_META[status.data.provider] : ""}</span></div>
    {saved ? <>
      {saved.analysisMarkdown ? <div className="markdown"><Markdown skipHtml remarkPlugins={[remarkGfm]} disallowedElements={["img"]}>{saved.analysisMarkdown}</Markdown></div> :
        <p className="muted">{saved.fallbackUsed ? "AI coaching was unavailable for this workout. Your Prompt Pack is ready." : "AI coaching is off. Copy your ready-made Prompt Pack into any chat AI."}</p>}
      {saved.fallbackUsed && saved.fallbackReason && <p className="small muted">{saved.fallbackReason}</p>}
      <div className="spread"><span className="eyebrow">Prompt Pack</span><span className="chip">≈ {saved.estimatedPromptTokens.toLocaleString()} tokens</span></div>
    </> : preparing ? <><h3>Preparing your workout review…</h3><p className="small muted">Your workout has synced. The review and Prompt Pack appear here when processing finishes.</p></> :
      report.error ? <p className="notice">{errorMessage(report.error)}</p> : <p role="status" className="muted">Loading workout review…</p>}
    {report.error && <button className="button" onClick={() => { setError(""); report.reload(); }}>Check again</button>}
    {(saved || preparing) && <button className={`button ${!saved?.analysisMarkdown && !preparing ? "primary" : ""}`} disabled={busy} onClick={copy}>
      <Copy size={17} />{preparing ? "Fetch & Copy Prompt Pack" : "Copy Prompt Pack"}</button>}
    {error && <p className="notice" role="status">{error}</p>}
    <PromptPackDialog pack={preview} onClose={() => setPreview(null)} />
  </GlassCard><GlassCard className="stack"><h2>How did it feel?</h2><p className="small muted">Add context to this workout and your next Prompt Pack.</p>
    <ContextComposer workoutId={workoutId} /></GlassCard></aside>;
}
