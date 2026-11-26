import { GlassCard } from "@/components/ui/GlassCard";
import { formatVolume, type Unit } from "@/lib/units";
import type { WeeklyVolumePoint } from "@/lib/api/types";
import { utcDay } from "@/lib/format";
import { SeriesPlot } from "./SeriesPlot";

export function WeeklyVolumeChart({ weeks, unit }: { weeks: WeeklyVolumePoint[]; unit: Unit }) {
  return <GlassCard><div className="spread"><h2>12-Week Volume</h2><span className="eyebrow">UTC weeks</span></div>
    <SeriesPlot label="Weekly lifted volume" zero points={weeks.map((p, i) => ({
      time: Date.parse(p.weekStart), label: utcDay(p.weekStart), detail: `Wk ${i + 1} · ${formatVolume(p.totalVolumeKg, unit)}`, value: p.totalVolumeKg,
    }))} />
  </GlassCard>;
}
