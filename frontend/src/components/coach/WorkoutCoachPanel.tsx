"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import Markdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { Copy, Maximize2, RefreshCw, Send, Sparkles, Trash2 } from "lucide-react";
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
import { ModalDialog } from "@/components/ui/ModalDialog";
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
  const [expanded, setExpanded] = useState(false);
  const [pendingPrompt, setPendingPrompt] = useState<string | null>(null);
  const threadRef = useRef<HTMLDivElement>(null);
  const scrollIntentRef = useRef<"none" | "top" | "bottom">("none");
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
  const hasThread = Boolean(saved && (saved.analysisMarkdown || conversation.length > 0 || aiEnabled));
  const headerProvider = saved?.analysisMarkdown
    ? PROVIDER_META[saved.modelProvider]
    : aiEnabled && status.data
      ? PROVIDER_META[status.data.provider]
      : saved
        ? PROVIDER_META[saved.modelProvider]
        : status.data
          ? PROVIDER_META[status.data.provider]
          : "";

  useEffect(() => {
    const el = threadRef.current;
    const intent = scrollIntentRef.current;
    if (!el || intent === "none") return;
    scrollIntentRef.current = "none";
    el.scrollTo?.({ top: intent === "top" ? 0 : el.scrollHeight, behavior: "smooth" });
  }, [pendingPrompt, conversation.length, saved?.analysisMarkdown, expanded]);

  function copy() {
    void run(async () => {
      const pack = await getPromptPack(workoutId);
      try {
        await navigator.clipboard.writeText(pack.markdown);
        toast("Prompt Pack copied.");
      } catch {
        setExpanded(false);
        setPreview(pack);
      }
      if (preparing) report.reload();
    }, (cause) => {
      if (cause instanceof ApiError && cause.status === 404) setError("Your Prompt Pack is still being prepared. Check again shortly.");
      else setError(errorMessage(cause));
    });
  }

  function generate() {
    void reviewAction.run(async () => {
      const updated = await generateWorkoutReview(workoutId);
      scrollIntentRef.current = "top";
      setLiveReport(updated);
      report.reload();
      toast("AI review ready.");
    });
  }

  function sendChat(text: string) {
    const trimmed = text.trim();
    if (!trimmed) return;
    setPendingPrompt(trimmed);
    scrollIntentRef.current = "bottom";
    void chatAction.run(async () => {
      try {
        const updated = await sendWorkoutCoachChat(workoutId, trimmed);
        scrollIntentRef.current = "bottom";
        setLiveReport(updated);
        setDraft("");
        report.reload();
      } finally {
        setPendingPrompt(null);
      }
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

  function renderHeaderActions(inModal: boolean) {
    return (
      <div className="coach-toolbar">
        {headerProvider && <span className="small font-semibold text-teal">{headerProvider}</span>}
        {saved && aiEnabled && saved.analysisMarkdown && (
          <button
            type="button"
            className="coach-tool-btn"
            aria-label="Regenerate review"
            title="Regenerate review"
            disabled={reviewAction.busy || busy || chatAction.busy}
            onClick={generate}
          >
            <RefreshCw size={15} className={reviewAction.busy ? "animate-spin" : undefined} />
          </button>
        )}
        {saved && aiEnabled && conversation.length > 0 && (
          <button
            type="button"
            className="coach-tool-btn"
            aria-label="Clear chat"
            title="Clear chat"
            disabled={chatAction.busy || reviewAction.busy}
            onClick={clearChat}
          >
            <Trash2 size={15} />
          </button>
        )}
        {!inModal && hasThread && (
          <button
            type="button"
            className="coach-tool-btn"
            aria-label="Expand AI Coach"
            title="Expand AI Coach"
            onClick={() => setExpanded(true)}
          >
            <Maximize2 size={15} />
          </button>
        )}
      </div>
    );
  }

  const coachBody = (
    <>
      {saved ? (
        <div ref={threadRef} className="coach-thread" aria-live="polite">
          <div className="coach-messages stack gap-3">
            {saved.analysisMarkdown ? (
              <article className="chat-msg assistant review-msg">
                <div className="spread mb-1.5">
                  <span className="coach-msg-label">Session review</span>
                  {reviewAction.busy && <span className="small muted">Refreshing…</span>}
                </div>
                <div className="markdown">
                  <Markdown skipHtml remarkPlugins={[remarkGfm]} disallowedElements={["img"]}>
                    {saved.analysisMarkdown}
                  </Markdown>
                </div>
              </article>
            ) : saved.fallbackUsed ? (
              <div className="chat-msg assistant stack gap-2">
                <p className="muted">AI coaching was unavailable when this workout synced. Your Prompt Pack is ready.</p>
                {saved.fallbackReason && <p className="small muted">{saved.fallbackReason}</p>}
              </div>
            ) : aiEnabled && status.data ? (
              <div className="chat-msg assistant stack gap-3">
                <p className="muted">
                  No AI review generated for this workout yet. Generate one now with {PROVIDER_META[status.data.provider]}
                  {status.data.modelName ? ` (${status.data.modelName})` : ""}, or copy your Prompt Pack.
                </p>
                <button
                  type="button"
                  className="button primary justify-self-start"
                  disabled={reviewAction.busy || busy || chatAction.busy}
                  onClick={generate}
                >
                  <Sparkles size={16} />
                  {reviewAction.busy ? "Generating review…" : "Generate AI review"}
                </button>
              </div>
            ) : (
              <p className="muted">AI coaching is off. Copy your ready-made Prompt Pack into any chat AI.</p>
            )}

            {aiEnabled && conversation.map((msg, i) => (
              <div key={`${msg.createdAt}-${i}`} className={`chat-msg ${msg.role === "user" ? "user" : "assistant"}`}>
                {msg.role === "assistant" ? (
                  <div className="markdown">
                    <Markdown skipHtml remarkPlugins={[remarkGfm]} disallowedElements={["img"]}>
                      {msg.content}
                    </Markdown>
                  </div>
                ) : (
                  <p>{msg.content}</p>
                )}
              </div>
            ))}

            {pendingPrompt && (
              <>
                <div className="chat-msg user"><p>{pendingPrompt}</p></div>
                <div className="chat-msg assistant muted small" role="status">Thinking…</div>
              </>
            )}

            {aiEnabled && conversation.length === 0 && !pendingPrompt && (
              <div className="row-wrap" aria-label="Suggested coach questions">
                {STARTER_PROMPTS.map((prompt) => (
                  <button
                    key={prompt}
                    type="button"
                    className="chip chat-starter"
                    disabled={chatAction.busy}
                    onClick={() => sendChat(prompt)}
                  >
                    {prompt}
                  </button>
                ))}
              </div>
            )}
          </div>
        </div>
      ) : (
        <div className="stack gap-2">
          {preparing ? (
            <>
              <h3>Preparing your workout review…</h3>
              <p className="small muted">Your workout has synced. The review and Prompt Pack appear here when processing finishes.</p>
            </>
          ) : report.error ? (
            <p className="notice">{errorMessage(report.error)}</p>
          ) : (
            <p role="status" className="muted">Loading workout review…</p>
          )}
          {report.error && (
            <button type="button" className="button justify-self-start" onClick={() => { setError(""); report.reload(); }}>
              Check again
            </button>
          )}
        </div>
      )}

      {(reviewAction.error || chatAction.error || error || (saved && aiEnabled) || saved || preparing) && (
        <div className="coach-footer stack gap-2">
          {reviewAction.error && <p className="notice" role="alert">{reviewAction.error}</p>}
          {chatAction.error && <p className="notice" role="alert">{chatAction.error}</p>}
          {error && <p className="notice" role="status">{error}</p>}
          {saved && aiEnabled && (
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
              <button
                type="submit"
                className="icon-button primary"
                aria-label="Send message"
                disabled={chatAction.busy || !draft.trim()}
              >
                <Send size={16} />
              </button>
            </form>
          )}
          {(saved || preparing) && (
            <div className="coach-pack-bar spread">
              <span className="small muted">
                {saved ? `Pack · ≈ ${saved.estimatedPromptTokens.toLocaleString()} tokens` : "Prompt Pack"}
              </span>
              <button
                type="button"
                className={`button pager-btn ${!saved?.analysisMarkdown && !preparing && !aiEnabled ? "primary" : ""}`}
                disabled={busy || reviewAction.busy}
                onClick={copy}
              >
                <Copy size={14} />
                {preparing ? "Fetch & Copy Prompt Pack" : "Copy Prompt Pack"}
              </button>
            </div>
          )}
        </div>
      )}
    </>
  );

  return (
    <aside id="coach-review" className="coach-rail stack">
      <GlassCard className={`coach-card${hasThread && !expanded ? " has-thread" : ""}`}>
        <div className="spread">
          <h2>AI Coach</h2>
          {!expanded && renderHeaderActions(false)}
        </div>
        {expanded ? (
          <div className="spread">
            <span className="small muted">Open in expanded reading view.</span>
            <button type="button" className="button pager-btn" onClick={() => setExpanded(false)}>
              Restore
            </button>
          </div>
        ) : (
          coachBody
        )}
      </GlassCard>

      <GlassCard className="stack">
        <h2>How did it feel?</h2>
        <p className="small muted">Add context to this workout and your next Prompt Pack.</p>
        <ContextComposer workoutId={workoutId} />
      </GlassCard>

      <ModalDialog
        open={expanded}
        onClose={() => setExpanded(false)}
        title="AI Coach"
        className="coach-modal"
        headerActions={renderHeaderActions(true)}
      >
        <div className="coach-modal-body">{coachBody}</div>
      </ModalDialog>

      <PromptPackDialog pack={preview} onClose={() => setPreview(null)} />
    </aside>
  );
}
