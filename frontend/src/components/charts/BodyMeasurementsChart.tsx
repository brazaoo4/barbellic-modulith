import type { BodyMeasurementResponse } from "@/lib/api/types";
import { formatWeight, type Unit } from "@/lib/units";
import { shortDate } from "@/lib/format";
import { SeriesPlot } from "./SeriesPlot";

export function BodyMeasurementsChart({ measurements, unit }: { measurements: BodyMeasurementResponse[]; unit: Unit }) {
  const hasFat = measurements.some((m) => m.bodyFat !== null);
  return <><p className="small muted">Weight ({unit}){hasFat && <span className="text-amber"> · Body fat (%) on its own scale</span>}</p>
    <SeriesPlot label="Body measurements" points={measurements.map((m) => ({
      time: Date.parse(m.takenAt), label: shortDate(m.takenAt), value: m.weightKg, secondary: m.bodyFat,
      detail: [shortDate(m.takenAt), m.weightKg !== null && formatWeight(m.weightKg, unit), m.bodyFat !== null && `${m.bodyFat}%`].filter(Boolean).join(" · "),
    }))} /></>;
}
