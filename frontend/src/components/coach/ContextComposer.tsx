"use client";

import { useId } from "react";
import { createContextNote } from "@/lib/api/coach";
import { useAction } from "@/lib/useAction";
import { useToast } from "@/components/ui/ToastProvider";

export function ContextComposer({ workoutId, onSaved }: { workoutId?: string; onSaved?: () => void }) {
  const id = useId();
  const { run, busy, error, setError } = useAction();
  const toast = useToast();
  function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const text = String(new FormData(form).get("text")).trim();
    if (!text) { setError("Write a note before saving."); return; }
    void run(async () => { await createContextNote(text, workoutId); form.reset(); onSaved?.(); toast("Recovery note saved."); });
  }
  return <form className="stack" onSubmit={submit}>
    <div className="field"><label htmlFor={id}>Recovery note</label>
      <textarea id={id} name="text" rows={2} maxLength={1000} placeholder="Slept 6.5h, left shoulder feels tight" required /></div>
    {error && <p className="notice" role="alert">{error}</p>}
    <button className="button justify-self-start" disabled={busy}>{busy ? "Saving…" : "Save note"}</button>
  </form>;
}
