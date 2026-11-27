"use client";

import Link from "next/link";
import { ArrowUpRight, Ellipsis } from "lucide-react";
import { useState } from "react";
import { GlassCard } from "@/components/ui/GlassCard";
import type { TrendStatus, WorkoutExerciseDetail, WorkoutSetDetail } from "@/lib/api/types";
import { SET_TYPE_LABELS } from "@/lib/copy/labels";
import { duration } from "@/lib/format";
import { describeNextTarget } from "@/lib/trend";
import { formatWeight, perSideReps, type Unit } from "@/lib/units";
import { AnomalyToggle } from "./AnomalyToggle";

function performance(set: WorkoutSetDetail, unit: Unit) {
  let strength = "";
  if (set.weightKg !== null) strength = formatWeight(set.weightKg, unit);
  if (set.reps !== null) strength += strength ? ` × ${set.reps}` : `${set.reps} reps`;
  return [strength, set.durationSec !== null && duration(set.durationSec), set.distanceMeters !== null && `${set.distanceMeters.toLocaleString()} m`].filter(Boolean).join(" · ") || "—";
}

export function ExerciseBlockCard({ exercise, unit, optimistic, busy, onChange, target, trend }: {
  exercise: WorkoutExerciseDetail; unit: Unit; optimistic?: boolean; busy: boolean; onChange: (value: boolean) => void; target?: number | null; trend?: TrendStatus | null;
}) {
  const [expanded, setExpanded] = useState(false);
  const excluded = optimistic ?? exercise.hasAnomalies;
  const canOverride = exercise.sets.some((set) => set.setType !== "WARMUP");
  const automatic = canOverride && (exercise.hasAnomalies || exercise.overrideResolution !== null || optimistic !== undefined);
  const meta = [
    exercise.unilateral ? "Unilateral (÷2)" : null,
    exercise.muscleGroup?.replace(/_/g, " "),
    exercise.equipmentCategory?.replace(/_/g, " "),
    exercise.supersetId != null ? `Superset #${exercise.supersetId + 1}` : null,
    exercise.restSeconds ? `Rest ${duration(exercise.restSeconds)}` : null,
  ].filter(Boolean).join(" · ");
  const targetHint = describeNextTarget(trend, target != null);
  return <GlassCard className="stack">
    <div className="spread"><div className="min-w-0">
      <Link className="row" href={`/exercises/${exercise.exerciseId}`}><h2>{exercise.exerciseTitle}</h2><ArrowUpRight size={16} /></Link>
      {meta && <p className="small muted capitalize mt-0.5">{meta}</p>}
    </div>
      <div className="row">
        {target != null && <span className="chip text-teal">Next {formatWeight(target, unit)}</span>}
        {canOverride && !automatic && <button className="icon-button" aria-label={`Review flags for ${exercise.exerciseTitle}`} aria-expanded={expanded} onClick={() => setExpanded(!expanded)}><Ellipsis size={18} /></button>}
      </div></div>
    {exercise.exerciseNotes && <p className="small muted break-words">{exercise.exerciseNotes}</p>}
    {(automatic || expanded) && <div className="flag-strip spread"><span className="small font-semibold text-amber">{exercise.hasAnomalies ? "Unusual jump (±25%)" : "Review this lift"}</span>
      <AnomalyToggle excluded={excluded} disabled={busy} onChange={onChange} /></div>}
    <table className="set-table"><caption className="sr-only">{exercise.exerciseTitle} sets</caption>
      <thead><tr><th scope="col">Set</th><th scope="col">Weight &amp; Reps</th><th scope="col">Est. 1RM</th></tr></thead>
      <tbody>{exercise.sets.map((set, i) => {
        const flagged = set.setType !== "WARMUP" && (optimistic ?? set.isAnomaly);
        const perSide = exercise.unilateral && set.setType !== "WARMUP" ? perSideReps(set.reps) : null;
        const setMeta = [perSide != null && `${perSide}/side`, set.rpe !== null && `RPE ${set.rpe}`].filter(Boolean).join(" · ");
        return <tr key={set.setId} className={flagged ? "excluded-set" : undefined}>
          <th scope="row">{i + 1}<span className="set-type">{SET_TYPE_LABELS[set.setType]}</span></th>
          <td>{performance(set, unit)}{setMeta && <span className="set-type">{setMeta}</span>}</td>
          <td>{formatWeight(set.calculatedE1rm, unit)}{flagged && <span className="sr-only"> (excluded)</span>}</td>
        </tr>;
      })}</tbody></table>
    {target != null && <div className="spread list-row">
      <div className="min-w-0"><span className="eyebrow">Next target</span>{targetHint && <p className="small muted">{targetHint}</p>}</div>
      <strong>{formatWeight(target, unit)}</strong>
    </div>}
  </GlassCard>;
}
