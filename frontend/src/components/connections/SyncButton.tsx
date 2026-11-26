"use client";

import { RefreshCw } from "lucide-react";
import { syncHevy } from "@/lib/api/connections";
import { ApiError, errorMessage } from "@/lib/api/problem";
import { useAction } from "@/lib/useAction";
import { useToast } from "@/components/ui/ToastProvider";

export function SyncButton({ onSync, compact = false }: { onSync: () => void; compact?: boolean }) {
  const { busy, run } = useAction();
  const toast = useToast();
  function sync() {
    void run(async () => {
      const result = await syncHevy();
      toast(result.workoutsSynced ? `${result.workoutsSynced} workout${result.workoutsSynced === 1 ? "" : "s"} synced.` : "Your workouts are up to date.");
      onSync();
    }, (cause) => {
      toast(cause instanceof ApiError && cause.isUpstreamUnavailable() ? "Hevy is unavailable right now. Try syncing again later." : errorMessage(cause));
      onSync();
    });
  }
  return <button type="button" className={compact ? "icon-button" : "button"} aria-label="Sync now" title="Sync now" aria-busy={busy} disabled={busy} onClick={sync}>
    <RefreshCw size={16} aria-hidden />{!compact && (busy ? "Syncing…" : "Sync now")}
  </button>;
}
