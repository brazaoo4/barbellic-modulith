"use client";

import Link from "next/link";
import { useCallback, useState } from "react";
import { ArrowLeft, ArrowRight, ChevronRight } from "lucide-react";
import { EmptyState, ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { listWorkouts } from "@/lib/api/progression";
import { duration, fullDate } from "@/lib/format";
import { formatVolume } from "@/lib/units";
import { useResource } from "@/lib/useResource";
import { useUnits } from "@/providers/UnitsProvider";

export default function WorkoutsPage() {
  const [filter, setFilter] = useState("all"), [page, setPage] = useState(0);
  const list = useResource(useCallback(() => listWorkouts(page, 20, filter === "all" ? undefined : filter === "flagged"), [page, filter]));
  const { unit } = useUnits();
  const data = list.data;
  return <div className="stack"><header className="page-head"><span className="eyebrow">Training journal</span><h1>Workout history</h1></header>
    <SegmentedControl label="Workout filter" value={filter} onChange={(value) => { setFilter(value); setPage(0); }}
      options={[{ value: "all", label: "All" }, { value: "flagged", label: "Flagged only" }, { value: "clean", label: "Clean only" }]} />
    {list.error ? <ErrorCard error={list.error} retry={list.reload} /> : !data ? <LoadingCard label="Loading workouts" /> : <>
      <GlassCard><div className="spread mb-2"><h2>Sessions</h2><span className="eyebrow">{data.totalElements} total</span></div>
        {!data.items.length && <EmptyState title="No workouts here yet">{filter === "all" ? "Connect Hevy or sync your account to bring in your sessions." : "No sessions match this filter."}</EmptyState>}
        {data.items.map((w) => <Link key={w.workoutId} className="list-row spread" href={`/workouts/${w.workoutId}`}>
          <div className="min-w-0"><div className="eyebrow">{fullDate(w.startedAt)}{w.endedAt && ` · ${duration(Math.max(0, (Date.parse(w.endedAt) - Date.parse(w.startedAt)) / 1000))}`}</div>
            <h3 className="my-1">{w.title}</h3><p className="small muted">{formatVolume(w.totalVolumeKg, unit, false)} · {w.exerciseCount} lifts · {w.totalSets} sets</p></div>
          <div className="row">{w.hasAnomalies && <span className="chip text-amber">Flagged</span>}<ChevronRight size={17} /></div></Link>)}
      </GlassCard>
      {data.totalPages > 0 && <nav aria-label="Workout pages" className="spread"><button className="button" disabled={data.page === 0} onClick={() => setPage(page - 1)}><ArrowLeft size={15} />Previous</button>
        <span className="small muted">{data.page + 1} / {data.totalPages}</span><button className="button" disabled={!data.hasNext} onClick={() => setPage(page + 1)}>Next <ArrowRight size={15} /></button></nav>}
    </>}
  </div>;
}
