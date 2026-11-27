"use client";

import { useCallback, useState } from "react";
import Markdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { Copy, RefreshCw, Send, Sparkles, Trash2 } from "lucide-react";
import {
  clearWorkoutCoachChat,
  generateWorkoutReview,
  getCoachStatus,
  getPromptPack,
  getWorkoutReport,
  sendWorkoutCoachChat,
} from "@/lib/api/coach";
import { ApiError, errorMessage } from "@/lib/api/problem";
import type { CoachingReportResponse, PromptPackResponse } from "@/lib/api/types";
import { PROVIDER_META } from "@/lib/copy/labels";
import { useAction } from "@/lib/useAction";
import { useResource } from "@/lib/useResource";
import { GlassCard } from "@/components/ui/GlassCard";
import { useToast } from "@/components/ui/ToastProvider";
import { ContextComposer } from "./ContextComposer";
import { PromptPackDialog } from "./PromptPackDialog";

const STARTER_PROMPTS = [
  "Break down my progression",
  "Why are my targets set here?",
  "What should I change next session?",
];

export function WorkoutCoachPanel({ workoutId }: { workoutId: string }) {
  const report = useResource(useCallback(() => getWorkoutReport(workoutId), [workoutId]));
  const status = useResource(getCoachStatus);
  const [preview, setPreview] = useState<PromptPackResponse | null>(null);
  const [liveReport, setLiveReport] = useState<CoachingReportResponse | null>(null);
  const [draft, setDraft] = useState("");
  const { busy, run, error, setError } = useAction();
  const reviewAction = useAction();
  const chatAction = useAction();
  const toast = useToast();
  const preparing = report.error instanceof ApiError && report.error.status === 404;
  const saved =
    liveReport && report.data && Date.parse(liveReport.generatedAt) >= Date.parse(report.data.generatedAt)
      ? liveReport
      : report.data;
  const conversation = saved?.conversation ?? [];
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
      const updated = await generateWorkoutReview(workoutId);
      setLiveReport(updated);
      report.reload();
      toast("AI review ready.");
    });
  }

  function sendChat(text: string) {
    const trimmed = text.trim();
    if (!trimmed) return;
    void chatAction.run(async () => {
      const updated = await sendWorkoutCoachChat(workoutId, trimmed);
      setLiveReport(updated);
      setDraft("");
      report.reload();
    });
  }

  function clearChat() {
    void chatAction.run(async () => {
      await clearWorkoutCoachChat(workoutId);
      if (saved) setLiveReport({ ...saved, conversation: [], generatedAt: new Date().toISOString() });
      report.reload();
      toast("Chat cleared.");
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
        <button type="button" className={`button ${!saved.analysisMarkdown ? "primary" : ""}`} disabled={reviewAction.busy || busy || chatAction.busy} onClick={generate}>
          {saved.analysisMarkdown ? <RefreshCw size={16} /> : <Sparkles size={16} />}
          {reviewAction.busy ? "Generating review…" : saved.analysisMarkdown ? "Regenerate review" : "Generate AI review"}
        </button>
      )}
      <button type="button" className={`button ${!saved?.analysisMarkdown && !preparing && !aiEnabled ? "primary" : ""}`} disabled={busy || reviewAction.busy} onClick={copy}>
        <Copy size={17} />{preparing ? "Fetch & Copy Prompt Pack" : "Copy Prompt Pack"}</button>
    </div>}
    {reviewAction.error && <p className="notice" role="alert">{reviewAction.error}</p>}
    {error && <p className="notice" role="status">{error}</p>}
    {saved && aiEnabled && (
      <div className="coach-chat stack gap-3">
        <div className="spread">
          <h3>Ask your coach</h3>
          {conversation.length > 0 && (
            <button type="button" className="text-link small row" disabled={chatAction.busy} onClick={clearChat}>
              <Trash2 size={13} />Clear
            </button>
          )}
        </div>
        {!conversation.length ? (
          <div className="row-wrap">
            {STARTER_PROMPTS.map((prompt) => (
              <button key={prompt} type="button" className="chip chat-starter" disabled={chatAction.busy} onClick={() => sendChat(prompt)}>
                {prompt}
              </button>
            ))}
          </div>
        ) : (
          <div className="chat-thread stack gap-2" aria-live="polite">
            {conversation.map((msg, i) => (
              <div key={`${msg.createdAt}-${i}`} className={`chat-msg ${msg.role === "user" ? "user" : "assistant"}`}>
                {msg.role === "assistant" ? (
                  <div className="markdown"><Markdown skipHtml remarkPlugins={[remarkGfm]} disallowedElements={["img"]}>{msg.content}</Markdown></div>
                ) : (
                  <p>{msg.content}</p>
                )}
              </div>
            ))}
          </div>
        )}
        <form className="chat-compose" onSubmit={(e) => { e.preventDefault(); sendChat(draft); }}>
          <input
            type="text"
            className="input"
            aria-label="Ask your coach"
            placeholder="Ask about a lift, target, or next session…"
            maxLength={1000}
            value={draft}
            disabled={chatAction.busy}
            onChange={(e) => setDraft(e.target.value)}
          />
          <button type="submit" className="icon-button primary" aria-label="Send message" disabled={chatAction.busy || !draft.trim()}>
            <Send size={16} />
          </button>
        </form>
        {chatAction.error && <p className="notice" role="alert">{chatAction.error}</p>}
      </div>
    )}
    <PromptPackDialog pack={preview} onClose={() => setPreview(null)} />
  </GlassCard><GlassCard className="stack"><h2>How did it feel?</h2><p className="small muted">Add context to this workout and your next Prompt Pack.</p>
    <ContextComposer workoutId={workoutId} /></GlassCard></aside>;
}
