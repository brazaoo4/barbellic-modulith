"use client";

import Link from "next/link";
import { ArrowUpRight } from "lucide-react";
import { ContextComposer } from "@/components/coach/ContextComposer";
import { EmptyState, ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";
import { getCoachStatus, listContextNotes } from "@/lib/api/coach";
import { listWorkouts } from "@/lib/api/progression";
import { PROVIDER_META } from "@/lib/copy/labels";
import { fullDate } from "@/lib/format";
import { useResource } from "@/lib/useResource";

const latestWorkout = () => listWorkouts(0, 1);
const channels = { PWA: "PWA", TELEGRAM: "Telegram", DISCORD: "Discord" };
export default function CoachPage() {
  const status = useResource(getCoachStatus), notes = useResource(listContextNotes), latest = useResource(latestWorkout);
  const workout = latest.data?.items[0];
  return <div className="stack"><header className="spread"><div className="page-head"><span className="eyebrow">Training journal</span><h1>Coach</h1></div>
    {status.data && <span className="chip text-teal"><i className="dot" />{status.data.aiEnabled
      ? `${PROVIDER_META[status.data.provider]}${status.data.modelName ? ` · ${status.data.modelName}` : ""}`
      : "Ready to copy"}</span>}</header>
    {status.error && <ErrorCard error={status.error} retry={status.reload} />}
    <div className="detail-grid"><div className="stack">
      {latest.error ? <ErrorCard error={latest.error} retry={latest.reload} /> : !latest.data ? <LoadingCard /> :
        <GlassCard className="stack"><span className="eyebrow">Latest workout review</span>
          {workout ? <><h2>{workout.title}</h2><p className="small muted">{fullDate(workout.startedAt)} · Workout review &amp; Prompt Pack</p>
            <Link className="button primary justify-self-start" href={`/workouts/${workout.workoutId}#coach-review`}>Open workout review <ArrowUpRight size={17} /></Link></> :
            <EmptyState title="No workouts to review yet">Sync a workout from Hevy to get a review and a portable Prompt Pack.</EmptyState>}</GlassCard>}
      <GlassCard className="stack"><h2>Log a recovery note</h2><p className="small muted">Sleep, fatigue and soreness from the last 14 days help put your training in context.</p>
        <ContextComposer onSaved={notes.reload} /></GlassCard>
    </div><div>{notes.error ? <ErrorCard error={notes.error} retry={notes.reload} /> : !notes.data ? <LoadingCard /> :
      <GlassCard><div className="spread mb-3"><h2>Recovery notes</h2><span className="eyebrow">Last 14 days</span></div>
        {!notes.data.length && <EmptyState title="Your note feed starts here">Write a note above or reply to your connected coach.</EmptyState>}
        {notes.data.map((note, i) => <article key={note.id ?? `${note.createdAt}-${i}`} className="list-row stack gap-2">
          <div className="spread"><time className="eyebrow" dateTime={note.createdAt}>{fullDate(note.createdAt)}</time><span className="chip">{channels[note.sourceChannel]}</span></div>
          <p className="break-words">{note.rawText}</p>
          <div className="row-wrap">{note.extractedSleepHours !== null && <span className="chip">Sleep {note.extractedSleepHours}h</span>}
            {note.fatigueScore !== null && <span className="chip">Fatigue {note.fatigueScore}</span>}
            {note.painLocations.map((area) => <span className="chip text-amber" key={area}>{area}</span>)}</div>
          {note.relatedWorkoutId && <Link className="text-link small" href={`/workouts/${note.relatedWorkoutId}`}>Related workout</Link>}
        </article>)}</GlassCard>}</div></div>
  </div>;
}
