import { ACWR_ZONE_META } from "@/lib/copy/labels";
import type { AcwrResult } from "@/lib/api/types";
import { GlassCard } from "@/components/ui/GlassCard";
import { InfoTooltip } from "@/components/ui/InfoTooltip";

export function TrainingLoadMeter({ acwr }: { acwr: AcwrResult }) {
  const baseline = acwr.zone === "INSUFFICIENT_DATA";
  const pin = Math.round(17 * Math.min(1, Math.max(0, (acwr.ratio - .4) / 1.4)));
  const meta = ACWR_ZONE_META[acwr.zone];
  return <GlassCard className="load-card">
    <div className="spread"><h2 className="metric-label">Training Load</h2><InfoTooltip label="How training load works">Last 7 days of volume vs. your rolling 8-week baseline, adjusted for rest weeks.</InfoTooltip></div>
    <span className={`small font-semibold ${meta.color}`}>{meta.label}</span>
    <div className="hero-number">{baseline ? "—" : acwr.ratio.toFixed(2)}</div>
    <div className="meter-ticks" role="img" aria-label={baseline ? "Building your training baseline" : `Training load ${acwr.ratio.toFixed(2)}: ${meta.label}`}>
      {Array.from({ length: 18 }, (_, index) => {
        const color = ["#60a5fa", "#34bfa8", "#099f7c", "#e4ad54", "#d57776"][Math.min(4, Math.floor(index / 4))];
        return <span key={index} style={{ background: baseline || index > pin + 1 ? "var(--color-hairline)" : index === pin ? "var(--color-ink)" : color }} />;
      })}
    </div>
    <div className="meter-axis"><span>Low</span><span>Optimal</span><span>High</span></div>
    {baseline && <p className="small muted">Needs 4 weeks of logged training.</p>}
  </GlassCard>;
}
