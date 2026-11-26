"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback } from "react";
import { ArrowLeft, ArrowUpRight } from "lucide-react";
import { StrengthProgressChart } from "@/components/charts/StrengthProgressChart";
import { EmptyState, ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";
import { AnomalyToggle, useAnomalyOverride } from "@/components/workouts/AnomalyToggle";
import { getExercise } from "@/lib/api/progression";
import { TREND_META } from "@/lib/copy/labels";
import { fullDate } from "@/lib/format";
import { formatWeight } from "@/lib/units";
import { useResource } from "@/lib/useResource";
import { useUnits } from "@/providers/UnitsProvider";

export default function ExercisePage() {
  const { exerciseId } = useParams<{ exerciseId: string }>();
  const exercise = useResource(useCallback(() => getExercise(exerciseId), [exerciseId]));
  const { unit } = useUnits();
  const { pending, change } = useAnomalyOverride(exercise.data, exercise.reload);
  if (exercise.error) return <ErrorCard error={exercise.error} retry={exercise.reload} missing="Lift not found" />;
  if (!exercise.data) return <LoadingCard label="Loading lift history" />;
  const data = exercise.data;
  const sessions = data.sessions.map((s) => s.workoutId === pending?.workoutId ? { ...s, anomalous: pending.anomaly } : s);
  const clean = sessions.filter((s) => !s.anomalous), flagged = sessions.filter((s) => s.anomalous).reverse();
  return <div className="stack"><header className="row"><Link className="icon-button" aria-label="Back to dashboard" href="/"><ArrowLeft size={18} /></Link>
    <div className="page-head"><span className="eyebrow">Exercise progression</span><h1>{data.exerciseTitle}</h1></div></header>
    <div className="three-metrics">{[
      { title: "Best Est. Max", value: formatWeight(data.bestE1rmKg, unit) },
      { title: "Trend", value: TREND_META[data.trend].label, color: TREND_META[data.trend].color },
      { title: "Next target", value: formatWeight(data.suggestedNextWeightKg, unit) },
    ].map((metric) => <GlassCard key={metric.title}><h2 className="metric-label">{metric.title}</h2><p className={`metric-value ${metric.color || ""} ${data.trend === "INSUFFICIENT" && metric.title === "Trend" ? "long-metric" : ""}`}>{metric.value}</p></GlassCard>)}</div>
    <StrengthProgressChart sessions={sessions} unit={unit} />
    <GlassCard amber={flagged.length > 0}><h2 className="mb-3">Flagged sessions</h2>
      {!flagged.length && <EmptyState title="No flagged sessions">All reviewed sessions are included in your progress.</EmptyState>}
      {flagged.map((s) => <div key={s.workoutId} className="spread list-row"><Link href={`/workouts/${s.workoutId}`}>
        <h3 className="row">{s.workoutTitle}<ArrowUpRight size={15} /></h3><p className="small muted">{fullDate(s.startedAt)} · {formatWeight(s.bestE1rmKg, unit)} est. max</p></Link>
        <AnomalyToggle excluded disabled={!!pending} onChange={(value) => change(s.workoutId, exerciseId, value)} /></div>)}
    </GlassCard>
    <GlassCard><h2 className="mb-3">Clean session history</h2>
      {!clean.length && <EmptyState title="No clean sessions yet" />}
      {clean.map((s) => <Link key={s.workoutId} href={`/workouts/${s.workoutId}`} className="spread list-row"><div>
        <h3>{s.workoutTitle}</h3><span className="eyebrow">{fullDate(s.startedAt)}</span></div>
        <span className="small">Est. max <strong>{formatWeight(s.bestE1rmKg, unit)}</strong></span></Link>)}
    </GlassCard>
  </div>;
}
