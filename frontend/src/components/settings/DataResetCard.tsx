"use client";

import { useState } from "react";
import { RotateCcw, Trash2 } from "lucide-react";
import { clearTrainingData } from "@/lib/api/auth";
import { syncHevy } from "@/lib/api/connections";
import { ApiError, errorMessage } from "@/lib/api/problem";
import { useAction } from "@/lib/useAction";
import { GlassCard } from "@/components/ui/GlassCard";
import { ModalDialog } from "@/components/ui/ModalDialog";
import { useToast } from "@/components/ui/ToastProvider";

export function DataResetCard() {
  const [open, setOpen] = useState(false);
  const [includePersonalLogs, setIncludePersonalLogs] = useState(false);
  const { run, busy, error, setError } = useAction();
  const toast = useToast();

  function performReset(reimport: boolean) {
    void run(async () => {
      await clearTrainingData(includePersonalLogs);
      if (reimport) {
        try {
          const result = await syncHevy();
          setOpen(false);
          toast(`Training data reset and ${result.workoutsSynced} workout${result.workoutsSynced === 1 ? "" : "s"} re-imported.`);
          return;
        } catch (cause) {
          setOpen(false);
          toast(
            cause instanceof ApiError && cause.status === 409
              ? "Training data deleted. Connect Hevy to re-import your workouts."
              : `Training data deleted, but re-import failed: ${errorMessage(cause)}`
          );
          return;
        }
      }
      setOpen(false);
      toast("Training data deleted. Click Sync now whenever you’re ready to re-import.");
    });
  }

  return (
    <GlassCard className="settings-full">
      <div className="spread gap-4">
        <div className="stack gap-2" style={{ maxWidth: "56ch" }}>
          <div className="row-wrap">
            <h2 className="row"><RotateCcw size={20} />Data &amp; re-import</h2>
            <span className="chip text-muted">Fresh start</span>
          </div>
          <p className="muted">
            Clear your synced workouts, strength trends, and coaching reports so you can re-import your full history cleanly from Hevy.
          </p>
        </div>
        <button
          type="button"
          className="button text-crimson shrink-0"
          onClick={() => { setError(""); setIncludePersonalLogs(false); setOpen(true); }}
        >
          <Trash2 size={16} />Delete training data
        </button>
      </div>

      <ModalDialog open={open} title="Delete training data?" onClose={() => setOpen(false)}>
        <div className="stack">
          <p className="muted">
            This removes all synced workouts, sets, progression trends, anomaly overrides, coaching reports, and resets your Hevy sync history. Your account and linked connections stay active.
          </p>
          <label className="row cursor-pointer small">
            <input
              type="checkbox"
              checked={includePersonalLogs}
              onChange={(e) => setIncludePersonalLogs(e.target.checked)}
              className="h-4 w-4 accent-[#0B0F19]"
            />
            <span>Also delete body measurements and recovery notes</span>
          </label>
          {error && <p className="notice" role="alert">{error}</p>}
          <div className="row-wrap">
            <button type="button" className="button" disabled={busy} onClick={() => setOpen(false)}>
              Cancel
            </button>
            <button type="button" className="button text-crimson" disabled={busy} onClick={() => performReset(false)}>
              {busy ? "Clearing…" : "Delete only"}
            </button>
            <button type="button" className="button primary" disabled={busy} onClick={() => performReset(true)}>
              {busy ? "Working…" : "Delete & re-import"}
            </button>
          </div>
        </div>
      </ModalDialog>
    </GlassCard>
  );
}
