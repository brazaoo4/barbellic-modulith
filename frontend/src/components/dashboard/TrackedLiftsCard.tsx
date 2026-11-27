"use client";

import Link from "next/link";
import { useState } from "react";
import { ArrowLeft, ArrowRight, Search, X } from "lucide-react";
import { EmptyState } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";
import type { ExerciseProgressionSummary } from "@/lib/api/types";
import { TREND_META } from "@/lib/copy/labels";
import { formatTopSet, formatWeight, perSideReps, type Unit } from "@/lib/units";

const PAGE_SIZE = 6;

function liftSubtitle(lift: ExerciseProgressionSummary, unit: Unit) {
  const topSet = formatTopSet(lift.lastTopWeightKg, lift.lastTopReps, unit);
  const perSide = lift.unilateral ? perSideReps(lift.lastTopReps) : null;
  const next = lift.suggestedNextWeightKg != null ? `Next ${formatWeight(lift.suggestedNextWeightKg, unit)}` : null;
  if (topSet) return [`Last ${topSet}${perSide != null ? ` (${perSide}/side)` : ""}`, next].filter(Boolean).join(" · ");
  if (lift.bestE1rmKg != null) return [`Est. 1RM ${formatWeight(lift.bestE1rmKg, unit)}`, next].filter(Boolean).join(" · ");
  return "No weighted sets yet";
}

export function TrackedLiftsCard({
  exercises,
  unit,
  className = "",
}: {
  exercises: ExerciseProgressionSummary[];
  unit: Unit;
  className?: string;
}) {
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(0);

  const normalized = query.trim().toLowerCase();
  const filtered = normalized
    ? exercises.filter((lift) => lift.exerciseTitle.toLowerCase().includes(normalized))
    : exercises;

  const totalPages = Math.ceil(filtered.length / PAGE_SIZE);
  const safePage = totalPages > 0 ? Math.min(page, totalPages - 1) : 0;
  const start = safePage * PAGE_SIZE;
  const visible = filtered.slice(start, start + PAGE_SIZE);

  return (
    <GlassCard className={className}>
      <div className="spread mb-3">
        <h2>Tracked lifts</h2>
        {exercises.length > 0 && (
          <div className="search-field">
            <Search size={15} className="search-icon" aria-hidden />
            <input
              type="search"
              aria-label="Search tracked lifts"
              placeholder="Search lifts…"
              value={query}
              onChange={(event) => {
                setQuery(event.target.value);
                setPage(0);
              }}
            />
            {query && (
              <button
                type="button"
                aria-label="Clear search"
                className="search-clear"
                onClick={() => {
                  setQuery("");
                  setPage(0);
                }}
              >
                <X size={14} />
              </button>
            )}
          </div>
        )}
      </div>

      {!exercises.length && (
        <EmptyState title="Your lifts will appear here">Sync a workout to start tracking strength.</EmptyState>
      )}
      {exercises.length > 0 && !filtered.length && (
        <EmptyState title="No matching lifts">Try a different search term.</EmptyState>
      )}
      {visible.map((lift) => (
        <Link key={lift.exerciseId} href={`/exercises/${lift.exerciseId}`} className="list-row spread">
          <div className="min-w-0">
            <h3>{lift.exerciseTitle}</h3>
            <p className="small muted">{liftSubtitle(lift, unit)}</p>
          </div>
          <span className={`small row font-semibold ${TREND_META[lift.trend].color}`}>
            <i className="dot" />
            {TREND_META[lift.trend].label}
          </span>
        </Link>
      ))}

      {(filtered.length > PAGE_SIZE || (normalized.length > 0 && filtered.length > 0)) && (
        <div className="pager-row">
          <span className="small muted">
            Showing {start + 1}–{start + visible.length} of {filtered.length}
          </span>
          {totalPages > 1 && (
            <nav aria-label="Tracked lifts pages" className="row">
              <button
                type="button"
                className="button pager-btn"
                disabled={safePage === 0}
                onClick={() => setPage(safePage - 1)}
              >
                <ArrowLeft size={14} />
                Prev
              </button>
              <span className="small muted">
                {safePage + 1} / {totalPages}
              </span>
              <button
                type="button"
                className="button pager-btn"
                disabled={safePage + 1 >= totalPages}
                onClick={() => setPage(safePage + 1)}
              >
                Next
                <ArrowRight size={14} />
              </button>
            </nav>
          )}
        </div>
      )}
    </GlassCard>
  );
}
