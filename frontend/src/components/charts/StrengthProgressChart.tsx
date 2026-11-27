"use client";

import { useState } from "react";
import type { ExerciseSessionPoint } from "@/lib/api/types";
import { formatTopSet, formatVolume, formatWeight, type Unit } from "@/lib/units";
import { shortDate } from "@/lib/format";
import { GlassCard } from "@/components/ui/GlassCard";
import { InfoTooltip } from "@/components/ui/InfoTooltip";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { SeriesPlot } from "./SeriesPlot";

type ProgressMetric = "weight" | "volume" | "e1rm";

export function StrengthProgressChart({ sessions, unit }: { sessions: ExerciseSessionPoint[]; unit: Unit }) {
  const hasTopWeight = sessions.some((p) => p.topWeightKg !== null && p.topWeightKg > 0);
  const [metric, setMetric] = useState<ProgressMetric | null>(null);
  const activeMetric: ProgressMetric = metric ?? (hasTopWeight ? "weight" : "e1rm");

  const points = sessions.flatMap((p) => {
    const topSet = formatTopSet(p.topWeightKg, p.topReps, unit);
    const flaggedTag = p.anomalous ? " · Flagged" : "";
    if (activeMetric === "weight") {
      if (p.topWeightKg === null) return [];
      const volTag = p.exerciseVolumeKg > 0 ? ` · Vol ${formatVolume(p.exerciseVolumeKg, unit)}` : "";
      return [{
        time: Date.parse(p.startedAt),
        label: shortDate(p.startedAt),
        value: p.topWeightKg,
        flagged: p.anomalous,
        detail: `${shortDate(p.startedAt)} · ${topSet ?? formatWeight(p.topWeightKg, unit)}${volTag}${flaggedTag}`,
      }];
    }
    if (activeMetric === "volume") {
      return [{
        time: Date.parse(p.startedAt),
        label: shortDate(p.startedAt),
        value: p.exerciseVolumeKg,
        flagged: p.anomalous,
        detail: `${shortDate(p.startedAt)} · ${formatVolume(p.exerciseVolumeKg, unit)}${topSet ? ` · Top ${topSet}` : ""}${flaggedTag}`,
      }];
    }
    if (p.bestE1rmKg === null) return [];
    return [{
      time: Date.parse(p.startedAt),
      label: shortDate(p.startedAt),
      value: p.bestE1rmKg,
      flagged: p.anomalous,
      detail: `${shortDate(p.startedAt)} · ${formatWeight(p.bestE1rmKg, unit)} est. 1RM${topSet ? ` · ${topSet}` : ""}${flaggedTag}`,
    }];
  });

  return (
    <GlassCard className="strength-chart">
      <div className="spread">
        <div className="row">
          <h2>Lift Progress</h2>
          <InfoTooltip align="left" label="How lift progress metrics work">
            Top weight shows your heaviest working set per session; Volume tracks total working kg lifted; Est. 1RM uses Brzycki (1–12 reps).
          </InfoTooltip>
        </div>
        <SegmentedControl
          compact
          label="Progress metric"
          value={activeMetric}
          onChange={setMetric}
          options={[
            { value: "weight", label: "Top weight" },
            { value: "volume", label: "Volume" },
            { value: "e1rm", label: "Est. 1RM" },
          ]}
        />
      </div>
      <p className="small muted mt-2">
        <span className="text-teal">Clean sessions</span> · <span className="text-amber">Flagged points</span>
      </p>
      <SeriesPlot
        key={activeMetric}
        label={`Lift progress (${activeMetric})`}
        zero={activeMetric === "volume"}
        points={points}
      />
    </GlassCard>
  );
}
