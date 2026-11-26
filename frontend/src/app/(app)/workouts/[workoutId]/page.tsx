"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback } from "react";
import { ArrowLeft } from "lucide-react";
import { EmptyState, ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { ExerciseBlockCard } from "@/components/workouts/ExerciseBlockCard";
import { WorkoutCoachPanel } from "@/components/coach/WorkoutCoachPanel";
import { useAnomalyOverride } from "@/components/workouts/AnomalyToggle";
import { getDashboard, getWorkout } from "@/lib/api/progression";
import { fullDate } from "@/lib/format";
import { formatVolume } from "@/lib/units";
import { useResource } from "@/lib/useResource";
import { useUnits } from "@/providers/UnitsProvider";

export default function WorkoutPage() {
  const { workoutId } = useParams<{ workoutId: string }>();
  const workout = useResource(useCallback(() => getWorkout(workoutId), [workoutId]));
  const summary = useResource(getDashboard);
  const { unit } = useUnits();
  function reconcile() { workout.reload(); summary.reload(); }
  const { pending, change } = useAnomalyOverride(workout.data, reconcile);
  if (workout.error) return <ErrorCard error={workout.error} retry={workout.reload} missing="Workout not found" />;
  if (!workout.data) return <LoadingCard label="Loading workout" />;
  const data = workout.data;
  const targets = new Map(summary.data?.trackedExercises.map((lift) => [lift.exerciseId, lift.suggestedNextWeightKg]));
  return <div className="stack"><header className="row"><Link className="icon-button" href="/workouts" aria-label="Back to workouts"><ArrowLeft size={18} /></Link>
    <div className="page-head"><span className="eyebrow">{fullDate(data.startedAt)} · Workout review</span><h1>{data.title}</h1>
      <p className="small muted">{formatVolume(data.totalVolumeKg, unit, false)} lifted · excludes warmups and flagged sets</p>
      {data.description && <p className="small break-words mt-1">{data.description}</p>}</div></header>
    <div className="detail-grid"><div className="stack">
      {!data.exercises.length && <EmptyState title="No sets recorded" />}
      {data.exercises.map((exercise) => <ExerciseBlockCard key={`${exercise.exerciseId}-${exercise.exerciseIndex}`} exercise={exercise} unit={unit}
        busy={!!pending} optimistic={pending?.exerciseId === exercise.exerciseId ? pending.anomaly : undefined}
        target={targets.get(exercise.exerciseId)} onChange={(value) => change(workoutId, exercise.exerciseId, value)} />)}
    </div><WorkoutCoachPanel key={workoutId} workoutId={workoutId} /></div>
  </div>;
}
