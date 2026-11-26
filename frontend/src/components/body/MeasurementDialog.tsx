"use client";

import { useState } from "react";
import { createMeasurement } from "@/lib/api/progression";
import { displayToKg, kgToDisplay } from "@/lib/units";
import { useAction } from "@/lib/useAction";
import { useUnits } from "@/providers/UnitsProvider";
import { DateTimePicker } from "@/components/ui/DateTimePicker";
import { ModalDialog } from "@/components/ui/ModalDialog";
import { useToast } from "@/components/ui/ToastProvider";

function MeasurementForm({ onSaved }: { onSaved: () => void }) {
  const { unit } = useUnits();
  const [takenAt, setTakenAt] = useState<Date | null>(null);
  const { busy, error, setError, run } = useAction();
  function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const weight = String(form.get("weight")).trim(), fat = String(form.get("fat")).trim();
    const weightKg = weight ? displayToKg(Number(weight), unit) : null;
    const bodyFat = fat ? Number(fat) : null;
    if (weightKg === null && bodyFat === null) { setError("Enter a weight or body fat percentage."); return; }
    if (weightKg !== null && (!Number.isFinite(weightKg) || weightKg <= 0 || weightKg > 500)) { setError("Weight must be above zero and no more than 500 kg."); return; }
    if (bodyFat !== null && (!Number.isFinite(bodyFat) || bodyFat < 1 || bodyFat > 75)) { setError("Body fat must be between 1 and 75%."); return; }
    void run(async () => {
      await createMeasurement({ weightKg, bodyFat, takenAt: (takenAt ?? new Date()).toISOString(), notes: String(form.get("notes")).trim() || null });
      onSaved();
    });
  }
  return <form className="stack" onSubmit={submit}><p className="small muted">Enter weight, body fat, or both.</p>
    <div className="field"><label htmlFor="body-weight">Weight ({unit})</label><input id="body-weight" name="weight" type="number" inputMode="decimal" min="0" max={kgToDisplay(500, unit)} step="any" /></div>
    <div className="field"><label htmlFor="body-fat">Body fat (%)</label><input id="body-fat" name="fat" type="number" inputMode="decimal" min="1" max="75" step="any" /></div>
    <DateTimePicker label="Measured at" value={takenAt} onChange={setTakenAt} />
    <div className="field"><label htmlFor="body-notes">Notes <span className="small muted">(optional)</span></label><textarea id="body-notes" name="notes" maxLength={1000} rows={2} /></div>
    {error && <p role="alert" className="notice">{error}</p>}
    <button className="button primary" disabled={busy}>{busy ? "Saving…" : "Save measurement"}</button>
  </form>;
}

export function MeasurementDialog({ open, onClose, onSaved }: { open: boolean; onClose: () => void; onSaved: () => void }) {
  const toast = useToast();
  return <ModalDialog open={open} title="Log measurement" onClose={onClose}><MeasurementForm onSaved={() => {
    onSaved(); onClose(); toast("Measurement saved.");
  }} /></ModalDialog>;
}
