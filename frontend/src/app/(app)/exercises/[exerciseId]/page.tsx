"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback, useState } from "react";
import { ArrowUpRight } from "lucide-react";
import { StrengthProgressChart } from "@/components/charts/StrengthProgressChart";
import { BackButton } from "@/components/ui/BackButton";
import { EmptyState, ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";
import { InfoTooltip } from "@/components/ui/InfoTooltip";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { useToast } from "@/components/ui/ToastProvider";
import { AnomalyToggle, useAnomalyOverride } from "@/components/workouts/AnomalyToggle";
import { ApiError } from "@/lib/api/problem";
import { getExercise, setExerciseUnilateral } from "@/lib/api/progression";
import { TREND_META } from "@/lib/copy/labels";
import { fullDate } from "@/lib/format";
import { describeNextTarget, describeTrend } from "@/lib/trend";
import { formatTopSet, formatVolume, formatWeight, perSideReps } from "@/lib/units";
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
  const toast = useToast();
  const [savingMode, setSavingMode] = useState(false);
  const [optimisticUnilateral, setOptimisticUnilateral] = useState<boolean | null>(null);
  const { pending, change } = useAnomalyOverride(exercise.data, exercise.reload);
  if (exercise.error) return <ErrorCard error={exercise.error} retry={exercise.reload} missing="Lift not found" />;
  if (!exercise.data) return <LoadingCard label="Loading lift history" />;
  const data = exercise.data;
  const unilateral = optimisticUnilateral ?? Boolean(data.unilateral);
  const sessions = data.sessions.map((s) => s.workoutId === pending?.workoutId ? { ...s, anomalous: pending.anomaly } : s);
  const clean = sessions.filter((s) => !s.anomalous);
  const cleanNewestFirst = [...clean].reverse();
  const flagged = sessions.filter((s) => s.anomalous).reverse();
  const bestSet = pickBestSet(clean);
  const bestSetLabel = formatTopSet(bestSet?.topWeightKg, bestSet?.topReps, unit);
  const bestPerSide = unilateral ? perSideReps(bestSet?.topReps) : null;
  const bestMeta = [
    bestPerSide != null && `${bestPerSide}/side`,
    bestSetLabel && data.bestE1rmKg != null && `Est. 1RM ${formatWeight(data.bestE1rmKg, unit)}`,
  ].filter(Boolean).join(" · ");
  const trendInfo = describeTrend(data.trend, clean, unit, unilateral);
  const targetHint = describeNextTarget(data.trend, data.suggestedNextWeightKg != null);

  async function toggleUnilateral(next: boolean) {
    if (next === unilateral || savingMode) return;
    setOptimisticUnilateral(next);
    setSavingMode(true);
    try {
      const updated = await setExerciseUnilateral(exerciseId, next);
      exercise.setData(updated);
      toast(next ? "Unilateral mode on — reps split per side." : "Standard rep mode restored.");
    } catch (err) {
      toast(err instanceof ApiError ? err.message : "Could not update rep mode.");
    } finally {
      setOptimisticUnilateral(null);
      setSavingMode(false);
    }
  }

  return <div className="stack"><header className="spread">
    <div className="row min-w-0"><BackButton fallbackHref="/" label="Go back" />
      <div className="page-head"><span className="eyebrow">Exercise progression</span><h1>{data.exerciseTitle}</h1></div></div>
    <div className="row">
      <SegmentedControl
        compact
        label="Rep logging mode"
        value={unilateral ? "unilateral" : "standard"}
        disabled={savingMode}
        onChange={(mode) => void toggleUnilateral(mode === "unilateral")}
        options={[
          { value: "standard", label: "Standard" },
          { value: "unilateral", label: "Unilateral (÷2)" },
        ]}
      />
      <InfoTooltip label="How unilateral mode works">
        Turn this on when you log both sides in one set (e.g. 20 reps = 10 per leg). Barbellic halves reps for est. 1RM, trends, and next targets while keeping total volume unchanged.
      </InfoTooltip>
    </div></header>
    <div className="three-metrics">
      <GlassCard>
        <h2 className="metric-label">Best Set</h2>
        <p className="metric-value">{bestSetLabel ?? formatWeight(data.bestE1rmKg, unit)}</p>
        {bestMeta && <span className="metric-sub">{bestMeta}</span>}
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
        const perSide = unilateral ? perSideReps(s.topReps) : null;
        const sub = [
          fullDate(s.startedAt),
          topSet,
          perSide != null && `${perSide}/side`,
          s.bestE1rmKg != null && `Est. 1RM ${formatWeight(s.bestE1rmKg, unit)}`,
        ].filter(Boolean).join(" · ");
        return <div key={s.workoutId} className="spread list-row"><Link href={`/workouts/${s.workoutId}`}>
          <h3 className="row">{s.workoutTitle}<ArrowUpRight size={15} /></h3><p className="small muted">{sub}</p></Link>
          <AnomalyToggle excluded disabled={!!pending} onChange={(value) => change(s.workoutId, exerciseId, value)} /></div>;
      })}
    </GlassCard>
    <GlassCard><h2 className="mb-3">Clean session history</h2>
      {!cleanNewestFirst.length && <EmptyState title="No clean sessions yet" />}
      {cleanNewestFirst.map((s) => {
        const topSet = formatTopSet(s.topWeightKg, s.topReps, unit);
        const perSide = unilateral ? perSideReps(s.topReps) : null;
        const meta = [
          perSide != null && `${perSide}/side`,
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
