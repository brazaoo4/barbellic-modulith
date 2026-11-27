"use client";

import { useCallback, useState } from "react";
import Markdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { Copy, RefreshCw, Sparkles } from "lucide-react";
import { generateWorkoutReview, getCoachStatus, getPromptPack, getWorkoutReport } from "@/lib/api/coach";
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
  const reviewAction = useAction();
  const toast = useToast();
  const preparing = report.error instanceof ApiError && report.error.status === 404;
  const saved = report.data;
  const aiEnabled = status.data?.aiEnabled === true;
  const headerProvider = saved?.analysisMarkdown
    ? PROVIDER_META[saved.modelProvider]
    : aiEnabled && status.data
      ? PROVIDER_META[status.data.provider]
      : saved
        ? PROVIDER_META[saved.modelProvider]
        : status.data
          ? PROVIDER_META[status.data.provider]
          : "";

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

  function generate() {
    void reviewAction.run(async () => {
      await generateWorkoutReview(workoutId);
      report.reload();
      toast("AI review ready.");
    });
  }

  return <aside id="coach-review" className="stack"><GlassCard className="stack">
    <div className="spread"><h2>AI Coach</h2><span className="small font-semibold text-teal">{headerProvider}</span></div>
    {saved ? <>
      {saved.analysisMarkdown ? <div className="markdown"><Markdown skipHtml remarkPlugins={[remarkGfm]} disallowedElements={["img"]}>{saved.analysisMarkdown}</Markdown></div> :
        saved.fallbackUsed ? <p className="muted">AI coaching was unavailable when this workout synced. Your Prompt Pack is ready.</p> :
        aiEnabled && status.data ? <p className="muted">No AI review generated for this workout yet. Generate one now with {PROVIDER_META[status.data.provider]}{status.data.modelName ? ` (${status.data.modelName})` : ""}, or copy your Prompt Pack.</p> :
        <p className="muted">AI coaching is off. Copy your ready-made Prompt Pack into any chat AI.</p>}
      {saved.fallbackUsed && saved.fallbackReason && <p className="small muted">{saved.fallbackReason}</p>}
      <div className="spread"><span className="eyebrow">Prompt Pack</span><span className="chip">≈ {saved.estimatedPromptTokens.toLocaleString()} tokens</span></div>
    </> : preparing ? <><h3>Preparing your workout review…</h3><p className="small muted">Your workout has synced. The review and Prompt Pack appear here when processing finishes.</p></> :
      report.error ? <p className="notice">{errorMessage(report.error)}</p> : <p role="status" className="muted">Loading workout review…</p>}
    {report.error && <button className="button" onClick={() => { setError(""); report.reload(); }}>Check again</button>}
    {(saved || preparing) && <div className="stack gap-2">
      {saved && aiEnabled && (
        <button type="button" className={`button ${!saved.analysisMarkdown ? "primary" : ""}`} disabled={reviewAction.busy || busy} onClick={generate}>
          {saved.analysisMarkdown ? <RefreshCw size={16} /> : <Sparkles size={16} />}
          {reviewAction.busy ? "Generating review…" : saved.analysisMarkdown ? "Regenerate review" : "Generate AI review"}
        </button>
      )}
      <button type="button" className={`button ${!saved?.analysisMarkdown && !preparing && !aiEnabled ? "primary" : ""}`} disabled={busy || reviewAction.busy} onClick={copy}>
        <Copy size={17} />{preparing ? "Fetch & Copy Prompt Pack" : "Copy Prompt Pack"}</button>
    </div>}
    {reviewAction.error && <p className="notice" role="alert">{reviewAction.error}</p>}
    {error && <p className="notice" role="status">{error}</p>}
    <PromptPackDialog pack={preview} onClose={() => setPreview(null)} />
  </GlassCard><GlassCard className="stack"><h2>How did it feel?</h2><p className="small muted">Add context to this workout and your next Prompt Pack.</p>
    <ContextComposer workoutId={workoutId} /></GlassCard></aside>;
}
