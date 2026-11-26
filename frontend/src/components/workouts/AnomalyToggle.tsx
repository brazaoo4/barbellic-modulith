"use client";

import { useState } from "react";
import { setAnomaly } from "@/lib/api/progression";
import { errorMessage } from "@/lib/api/problem";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { useToast } from "@/components/ui/ToastProvider";

export function useAnomalyOverride<T>(record: T | undefined, reload: () => void) {
  const [edit, setEdit] = useState<{ source: T; workoutId: string; exerciseId: string; anomaly: boolean } | null>(null);
  const toast = useToast();
  // Keep the optimistic choice until the authoritative GET replaces this snapshot.
  const pending = edit && edit.source === record ? edit : null;
  async function change(workoutId: string, exerciseId: string, anomaly: boolean) {
    if (!record || pending) return;
    setEdit({ source: record, workoutId, exerciseId, anomaly });
    try { await setAnomaly(workoutId, exerciseId, anomaly); reload(); }
    catch (error) { setEdit(null); toast(errorMessage(error)); }
  }
  return { pending, change };
}
export function AnomalyToggle({ excluded, onChange, disabled }: { excluded: boolean; onChange: (value: boolean) => void; disabled: boolean }) {
  return <SegmentedControl label="Include this lift in your progress" value={excluded ? "excluded" : "real"} disabled={disabled}
    options={[{ value: "excluded", label: "Excluded" }, { value: "real", label: "Keep real" }]} onChange={(value) => onChange(value === "excluded")} />;
}
