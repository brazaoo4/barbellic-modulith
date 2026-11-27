"use client";

import { useState } from "react";
import { Link2 } from "lucide-react";
import { getHevyStatus, unlinkHevy } from "@/lib/api/connections";
import { fullDate, timeAgo } from "@/lib/format";
import { useAction } from "@/lib/useAction";
import { useResource } from "@/lib/useResource";
import { ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";
import { ModalDialog } from "@/components/ui/ModalDialog";
import { useToast } from "@/components/ui/ToastProvider";
import { HevyConnectForm } from "./HevyConnectForm";
import { SyncButton } from "./SyncButton";

const labels = { CONNECTED: "Connected", NEEDS_REAUTH: "Reconnect Hevy", DISCONNECTED: "Disconnected" };
const methods = { OAUTH_CREDENTIALS: "Hevy Account", PRO_API_KEY: "Hevy PRO Key", CSV_IMPORT: "CSV" };

export function HevySettings() {
  const status = useResource(getHevyStatus);
  const [confirm, setConfirm] = useState(false);
  const { busy, error, setError, run } = useAction();
  const toast = useToast();
  if (status.error) return <ErrorCard error={status.error} retry={status.reload} />;
  if (!status.data) return <LoadingCard label="Loading Hevy connection" />;
  const { status: state, authType, lastSyncedAt, errorMessage } = status.data;
  return <GlassCard className="settings-card"><div className="spread"><h2 className="row"><Link2 size={20} />Hevy</h2>
    <span className={`chip ${state === "CONNECTED" ? "text-emerald" : state === "NEEDS_REAUTH" ? "text-amber" : "text-muted"}`}>{labels[state]}</span></div>
    {authType && <p className="small muted">{methods[authType]}{lastSyncedAt && <time dateTime={lastSyncedAt} title={fullDate(lastSyncedAt)}> · Last synced {timeAgo(lastSyncedAt)}</time>}</p>}
    {state === "NEEDS_REAUTH" && <p className="notice">{errorMessage || "Reconnect your Hevy account to resume syncing."}</p>}
    {state !== "CONNECTED" && <HevyConnectForm onConnected={() => { status.reload(); toast("Hevy connection updated."); }} />}
    {state !== "DISCONNECTED" && (
      <div className="settings-card-footer row-wrap">
        {state === "CONNECTED" && <SyncButton onSync={status.reload} />}
        <button className="button" onClick={() => { setError(""); setConfirm(true); }}>Disconnect Hevy</button>
      </div>
    )}
    <ModalDialog open={confirm} title="Disconnect Hevy?" onClose={() => setConfirm(false)}><div className="stack">
      <p>Syncing will stop. Your workouts and lifting history stay in Barbellic.</p>{error && <p className="notice" role="alert">{error}</p>}
      <div className="row-wrap"><button className="button" onClick={() => setConfirm(false)}>Cancel</button>
        <button className="button primary" disabled={busy} onClick={() => run(async () => { await unlinkHevy(); setConfirm(false); status.reload(); toast("Hevy disconnected."); })}>Confirm disconnect</button></div>
    </div></ModalDialog>
  </GlassCard>;
}
