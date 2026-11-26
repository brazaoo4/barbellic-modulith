"use client";

import Link from "next/link";
import { useState } from "react";
import { ArrowUpRight, ChevronRight, Plus, X } from "lucide-react";
import { TrainingLoadMeter } from "@/components/charts/TrainingLoadMeter";
import { WeeklyVolumeChart } from "@/components/charts/WeeklyVolumeChart";
import { MeasurementDialog } from "@/components/body/MeasurementDialog";
import { SyncButton } from "@/components/connections/SyncButton";
import { EmptyState, ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";
import { getHevyStatus } from "@/lib/api/connections";
import { getDashboard, getWeeklyVolume, listMeasurements, listWorkouts } from "@/lib/api/progression";
import { TREND_META } from "@/lib/copy/labels";
import { shortDate, timeAgo } from "@/lib/format";
import { formatVolume, formatWeight } from "@/lib/units";
import { useResource } from "@/lib/useResource";
import { useUnits } from "@/providers/UnitsProvider";

const checkHistory = () => listWorkouts(0, 1);
function OnboardingPrompt() {
  const history = useResource(checkHistory);
  const [dismissed, setDismissed] = useState(false);
  if (dismissed || history.data?.totalElements !== 0) return null;
  return <GlassCard className="spread"><div className="stack gap-1"><h2>Start with your first sync</h2>
    <p className="small muted">Connect Hevy to see your workouts and training trends here.</p></div>
    <div className="row"><Link className="button primary" href="/onboarding">Get started <ArrowUpRight size={16} /></Link>
      <button aria-label="Dismiss onboarding" className="icon-button" onClick={() => setDismissed(true)}><X size={16} /></button></div></GlassCard>;
}

export default function Home() {
  const dashboard = useResource(getDashboard), weeks = useResource(getWeeklyVolume);
  const hevy = useResource(getHevyStatus), body = useResource(listMeasurements);
  const [logOpen, setLogOpen] = useState(false);
  const { unit } = useUnits();
  const data = dashboard.data, connection = hevy.data;
  const latest = body.data?.at(-1);
  function synced() { dashboard.reload(); weeks.reload(); hevy.reload(); }
  return <div className="stack">
    <header className="spread"><div className="page-head"><h1 className="wordmark lg:hidden">Barbellic</h1><h1 className="hidden lg:block">Training overview</h1></div>
      {connection && <div className="row"><Link className="chip sync-chip" href={connection.status === "DISCONNECTED" ? "/onboarding" : "/settings"}>
        <span className={`dot ${connection.status === "CONNECTED" ? "text-emerald" : "text-amber"}`} />
        {connection.status === "CONNECTED" ? connection.lastSyncedAt ? `Hevy synced ${timeAgo(connection.lastSyncedAt)}` : "Hevy connected" :
          connection.status === "NEEDS_REAUTH" ? "Reconnect Hevy" : "Connect Hevy"}</Link>
        {connection.status === "CONNECTED" && <SyncButton compact onSync={synced} />}</div>}
    </header>
    {hevy.error && <ErrorCard error={hevy.error} retry={hevy.reload} />}
    {connection?.status === "DISCONNECTED" && data?.workoutsCompletedLast30Days === 0 && !data.recentWorkouts.length && <OnboardingPrompt />}
    <div className="dashboard-grid">
      <div className="dash-wide">{dashboard.error ? <ErrorCard error={dashboard.error} retry={dashboard.reload} /> : !data ? <LoadingCard /> :
        <div className="hero-grid"><TrainingLoadMeter acwr={data.acwr} /><div className="hero-tiles">
          <GlassCard><h2 className="metric-label">30-Day Lifted</h2><p className="stat-value" title={formatVolume(data.totalVolumeLast30DaysKg, unit, false)}>
            {formatVolume(data.totalVolumeLast30DaysKg, unit).split(" ")[0]} <small>{unit}</small></p></GlassCard>
          <GlassCard><h2 className="metric-label">Workouts</h2><p className="stat-value">{data.workoutsCompletedLast30Days} <small>sessions</small></p></GlassCard>
        </div></div>}</div>
      <div className="dash-side">{weeks.error ? <ErrorCard error={weeks.error} retry={weeks.reload} /> : weeks.data ? <WeeklyVolumeChart weeks={weeks.data} unit={unit} /> : <LoadingCard label="Loading weekly volume" />}</div>
      {data && <><GlassCard className="dash-wide"><div className="spread mb-3"><h2>Tracked lifts</h2><span className="eyebrow">Strength trends</span></div>
        {!data.trackedExercises.length && <EmptyState title="Your lifts will appear here">Sync a workout to start tracking strength.</EmptyState>}
        {data.trackedExercises.map((lift) => <Link key={lift.exerciseId} href={`/exercises/${lift.exerciseId}`} className="list-row spread">
          <div className="min-w-0"><h3>{lift.exerciseTitle}</h3><p className="small muted">Est. max {formatWeight(lift.bestE1rmKg, unit)} · Next target {formatWeight(lift.suggestedNextWeightKg, unit)}</p></div>
          <span className={`small row font-semibold ${TREND_META[lift.trend].color}`}><i className="dot" />{TREND_META[lift.trend].label}</span>
        </Link>)}</GlassCard>
        <GlassCard className="dash-side"><div className="spread mb-3"><h2>Recent workouts</h2><Link className="text-link small" href="/workouts">View all</Link></div>
          {!data.recentWorkouts.length && <EmptyState title="No workouts in the last 30 days">Your full history is in Workouts.</EmptyState>}
          {data.recentWorkouts.map((w) => <Link key={w.workoutId} href={`/workouts/${w.workoutId}`} className="list-row spread">
            <div><h3>{w.title}</h3><p className="small muted">{shortDate(w.startedAt)} · {formatVolume(w.volumeKg, unit)} · {w.totalSets} sets</p></div>
            {w.hasAnomalies ? <span className="chip text-amber">Flagged</span> : <ChevronRight size={17} />}</Link>)}</GlassCard></>}
    </div>
    {body.error ? <ErrorCard error={body.error} retry={body.reload} /> : !body.data ? <LoadingCard label="Loading check-ins" /> :
      <GlassCard className="spread"><div><Link href="/body" className="row"><h2>Body progress</h2><ArrowUpRight size={17} /></Link>
        <p className="small muted mt-1">{latest ? [shortDate(latest.takenAt), latest.weightKg !== null && formatWeight(latest.weightKg, unit), latest.bodyFat !== null && `${latest.bodyFat}% body fat`].filter(Boolean).join(" · ") : "Track weight and body fat with a quick check-in."}</p></div>
        <button className="button" onClick={() => setLogOpen(true)}><Plus size={16} />Log check-in</button></GlassCard>}
    <MeasurementDialog open={logOpen} onClose={() => setLogOpen(false)} onSaved={body.reload} />
  </div>;
}
