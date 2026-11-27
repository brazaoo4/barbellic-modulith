import { GlassCard } from "@/components/ui/GlassCard";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { formatVolume, type Unit } from "@/lib/units";
import type { WeeklyVolumePoint } from "@/lib/api/types";
import { utcDay } from "@/lib/format";
import { SeriesPlot } from "./SeriesPlot";

export type VolumeRange = "4" | "12" | "26" | "52";

const RANGE_OPTIONS: readonly { value: VolumeRange; label: string }[] = [
  { value: "4", label: "4w" },
  { value: "12", label: "12w" },
  { value: "26", label: "6m" },
  { value: "52", label: "1y" },
];

export function WeeklyVolumeChart({
  weeks,
  unit,
  range,
  onRangeChange,
  loading = false,
}: {
  weeks: WeeklyVolumePoint[];
  unit: Unit;
  range?: VolumeRange;
  onRangeChange?: (range: VolumeRange) => void;
  loading?: boolean;
}) {
  return (
    <GlassCard>
      <div className="spread">
        <h2>Weekly Volume</h2>
        {range && onRangeChange && (
          <SegmentedControl
            compact
            label="Volume range"
            value={range}
            onChange={onRangeChange}
            options={RANGE_OPTIONS}
          />
        )}
      </div>
      {loading && !weeks.length ? (
        <div className="skeleton mt-4" style={{ height: "11rem" }} aria-label="Loading weekly volume" />
      ) : (
        <SeriesPlot
          key={range ?? weeks.length}
          label="Weekly lifted volume"
          zero
          points={weeks.map((p) => {
            const sessionsLabel = p.workoutCount > 0 ? ` · ${p.workoutCount} ${p.workoutCount === 1 ? "session" : "sessions"}` : "";
            return {
              time: Date.parse(p.weekStart),
              label: utcDay(p.weekStart),
              detail: `${utcDay(p.weekStart)} · ${formatVolume(p.totalVolumeKg, unit)}${sessionsLabel}`,
              value: p.totalVolumeKg,
            };
          })}
        />
      )}
    </GlassCard>
  );
}
