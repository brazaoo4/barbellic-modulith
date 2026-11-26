import type { ExerciseSessionPoint } from "@/lib/api/types";
import { formatWeight, type Unit } from "@/lib/units";
import { shortDate } from "@/lib/format";
import { GlassCard } from "@/components/ui/GlassCard";
import { InfoTooltip } from "@/components/ui/InfoTooltip";
import { SeriesPlot } from "./SeriesPlot";

export function StrengthProgressChart({ sessions, unit }: { sessions: ExerciseSessionPoint[]; unit: Unit }) {
  return <GlassCard className="strength-chart"><div className="spread"><h2>Estimated 1-Rep Max</h2><InfoTooltip label="How estimated max works">Brzycki estimate: weight × 36 ÷ (37 − reps), for working sets of 1–12 reps.</InfoTooltip></div>
    <p className="small muted mt-2"><span className="text-teal">Clean sessions</span> · <span className="text-amber">Flagged points</span></p>
    <SeriesPlot label="Estimated 1-rep max history" points={sessions.filter((p) => p.bestE1rmKg !== null).map((p) => ({
      time: Date.parse(p.startedAt), label: shortDate(p.startedAt), value: p.bestE1rmKg, flagged: p.anomalous,
      detail: `${shortDate(p.startedAt)} · ${formatWeight(p.bestE1rmKg, unit)}${p.anomalous ? " · Flagged" : ""}`,
    }))} />
  </GlassCard>;
}
