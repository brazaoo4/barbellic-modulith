"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback } from "react";
import { ArrowLeft, ArrowUpRight } from "lucide-react";
import { StrengthProgressChart } from "@/components/charts/StrengthProgressChart";
import { EmptyState, ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";
import { InfoTooltip } from "@/components/ui/InfoTooltip";
import { AnomalyToggle, useAnomalyOverride } from "@/components/workouts/AnomalyToggle";
import { getExercise } from "@/lib/api/progression";
import { TREND_META } from "@/lib/copy/labels";
import { fullDate } from "@/lib/format";
import { describeNextTarget, describeTrend } from "@/lib/trend";
import { formatTopSet, formatVolume, formatWeight } from "@/lib/units";
import { useResource } from "@/lib/useResource";
import { useUnits } from "@/providers/UnitsProvider";

function pickBestSet(sessions: { topWeightKg: number | null; topReps: number | null }[]) {
  let best: { topWeightKg: number | null; topReps: number | null } | null = null;
  for (const s of sessions) {
    if (s.topWeightKg == null && s.topReps == null) continue;
    if (!best) {
      best = s;
      continue;
    }
    const w = s.topWeightKg ?? 0;
    const bw = best.topWeightKg ?? 0;
    if (w > bw || (w === bw && (s.topReps ?? 0) > (best.topReps ?? 0))) {
      best = s;
    }
  }
  return best;
}

export default function ExercisePage() {
  const { exerciseId } = useParams<{ exerciseId: string }>();
  const exercise = useResource(useCallback(() => getExercise(exerciseId), [exerciseId]));
  const { unit } = useUnits();
  const { pending, change } = useAnomalyOverride(exercise.data, exercise.reload);
  if (exercise.error) return <ErrorCard error={exercise.error} retry={exercise.reload} missing="Lift not found" />;
  if (!exercise.data) return <LoadingCard label="Loading lift history" />;
  const data = exercise.data;
  const sessions = data.sessions.map((s) => s.workoutId === pending?.workoutId ? { ...s, anomalous: pending.anomaly } : s);
  const clean = sessions.filter((s) => !s.anomalous);
  const cleanNewestFirst = [...clean].reverse();
  const flagged = sessions.filter((s) => s.anomalous).reverse();
  const bestSet = pickBestSet(clean);
  const bestSetLabel = formatTopSet(bestSet?.topWeightKg, bestSet?.topReps, unit);
  const trendInfo = describeTrend(data.trend, clean, unit);
  const targetHint = describeNextTarget(data.trend, data.suggestedNextWeightKg != null);
  return <div className="stack"><header className="row"><Link className="icon-button" aria-label="Back to dashboard" href="/"><ArrowLeft size={18} /></Link>
    <div className="page-head"><span className="eyebrow">Exercise progression</span><h1>{data.exerciseTitle}</h1></div></header>
    <div className="three-metrics">
      <GlassCard>
        <h2 className="metric-label">Best Set</h2>
        <p className="metric-value">{bestSetLabel ?? formatWeight(data.bestE1rmKg, unit)}</p>
        {bestSetLabel && data.bestE1rmKg != null && (
          <span className="metric-sub">Est. 1RM {formatWeight(data.bestE1rmKg, unit)}</span>
        )}
      </GlassCard>
      <GlassCard>
        <div className="spread">
          <h2 className="metric-label">Trend</h2>
          <InfoTooltip label="How trend is calculated">{trendInfo.detail}</InfoTooltip>
        </div>
        <p className={`metric-value ${TREND_META[data.trend].color} ${data.trend === "INSUFFICIENT" ? "long-metric" : ""}`}>{TREND_META[data.trend].label}</p>
        <span className="metric-sub">{trendInfo.summary}</span>
      </GlassCard>
      <GlassCard>
        <h2 className="metric-label">Next target</h2>
        <p className="metric-value">{formatWeight(data.suggestedNextWeightKg, unit)}</p>
        {targetHint && <span className="metric-sub">{targetHint}</span>}
      </GlassCard>
    </div>
    <StrengthProgressChart sessions={sessions} unit={unit} />
    <GlassCard amber={flagged.length > 0}><h2 className="mb-3">Flagged sessions</h2>
      {!flagged.length && <EmptyState title="No flagged sessions">All reviewed sessions are included in your progress.</EmptyState>}
      {flagged.map((s) => {
        const topSet = formatTopSet(s.topWeightKg, s.topReps, unit);
        const sub = [fullDate(s.startedAt), topSet, s.bestE1rmKg != null && `Est. 1RM ${formatWeight(s.bestE1rmKg, unit)}`].filter(Boolean).join(" · ");
        return <div key={s.workoutId} className="spread list-row"><Link href={`/workouts/${s.workoutId}`}>
          <h3 className="row">{s.workoutTitle}<ArrowUpRight size={15} /></h3><p className="small muted">{sub}</p></Link>
          <AnomalyToggle excluded disabled={!!pending} onChange={(value) => change(s.workoutId, exerciseId, value)} /></div>;
      })}
    </GlassCard>
    <GlassCard><h2 className="mb-3">Clean session history</h2>
      {!cleanNewestFirst.length && <EmptyState title="No clean sessions yet" />}
      {cleanNewestFirst.map((s) => {
        const topSet = formatTopSet(s.topWeightKg, s.topReps, unit);
        const meta = [
          s.exerciseVolumeKg > 0 && `Vol ${formatVolume(s.exerciseVolumeKg, unit)}`,
          topSet && s.bestE1rmKg != null && `Est. 1RM ${formatWeight(s.bestE1rmKg, unit)}`,
        ].filter(Boolean).join(" · ");
        return <Link key={s.workoutId} href={`/workouts/${s.workoutId}`} className="spread list-row">
          <div><h3>{s.workoutTitle}</h3><span className="eyebrow">{fullDate(s.startedAt)}</span></div>
          <div className="session-metric">
            <strong>{topSet ?? formatWeight(s.bestE1rmKg, unit)}</strong>
            {meta && <span className="small muted">{meta}</span>}
          </div>
        </Link>;
      })}
    </GlassCard>
  </div>;
}
