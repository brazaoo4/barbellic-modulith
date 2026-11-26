"use client";

import { useCallback, useState } from "react";
import { Plus, Trash2 } from "lucide-react";
import { BodyMeasurementsChart } from "@/components/charts/BodyMeasurementsChart";
import { MeasurementDialog } from "@/components/body/MeasurementDialog";
import { EmptyState, ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";
import { ModalDialog } from "@/components/ui/ModalDialog";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { useToast } from "@/components/ui/ToastProvider";
import { deleteMeasurement, listMeasurements } from "@/lib/api/progression";
import type { BodyMeasurementResponse } from "@/lib/api/types";
import { fullDate } from "@/lib/format";
import { formatWeight } from "@/lib/units";
import { useAction } from "@/lib/useAction";
import { useResource } from "@/lib/useResource";
import { useUnits } from "@/providers/UnitsProvider";

export default function BodyPage() {
  const [range, setRange] = useState("90");
  const [open, setOpen] = useState(false);
  const [removing, setRemoving] = useState<BodyMeasurementResponse | null>(null);
  const measurements = useResource(useCallback(() => listMeasurements(Number(range)), [range]));
  const { unit } = useUnits();
  const { busy, error, setError, run } = useAction();
  const toast = useToast();
  return <div className="stack">
    <header className="spread"><div className="page-head"><span className="eyebrow">Your check-ins</span><h1>Body progress</h1></div>
      <button className="button primary" onClick={() => setOpen(true)}><Plus size={17} />Log measurement</button></header>
    <SegmentedControl label="Measurement range" value={range} onChange={setRange} options={[{ label: "30d", value: "30" }, { label: "90d", value: "90" }, { label: "1y", value: "365" }]} />
    {measurements.error ? <ErrorCard error={measurements.error} retry={measurements.reload} /> : !measurements.data ? <LoadingCard /> : <>
      <GlassCard className="stack"><h2>Weight &amp; body fat</h2><BodyMeasurementsChart measurements={measurements.data} unit={unit} /></GlassCard>
      <GlassCard><h2 className="mb-3">Measurement history</h2>{!measurements.data.length && <EmptyState title="No measurements yet">Log a check-in to start your history.</EmptyState>}
        {[...measurements.data].reverse().map((m) => <div className="list-row spread" key={m.id}>
          <div className="min-w-0"><span className="eyebrow">{fullDate(m.takenAt)}</span>
            <h3>{[m.weightKg !== null && formatWeight(m.weightKg, unit), m.bodyFat !== null && `${m.bodyFat}% body fat`].filter(Boolean).join(" · ")}</h3>
            {m.notes && <p className="small muted break-words">{m.notes}</p>}</div>
          <button aria-label={`Delete measurement from ${fullDate(m.takenAt)}`} className="icon-button" onClick={() => { setError(""); setRemoving(m); }}><Trash2 size={16} /></button>
        </div>)}</GlassCard>
    </>}
    <MeasurementDialog open={open} onClose={() => setOpen(false)} onSaved={measurements.reload} />
    <ModalDialog title="Delete this measurement?" open={!!removing} onClose={() => setRemoving(null)}><div className="stack">
      <p>This removes the check-in from your history and chart.</p>{error && <p className="notice" role="alert">{error}</p>}
      <div className="row-wrap"><button className="button" onClick={() => setRemoving(null)}>Cancel</button>
        <button className="button primary" disabled={busy} onClick={() => removing && run(async () => {
          await deleteMeasurement(removing.id); setRemoving(null); measurements.reload(); toast("Measurement deleted.");
        })}>Delete measurement</button></div></div></ModalDialog>
  </div>;
}
