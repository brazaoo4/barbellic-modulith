import { render, screen } from "@testing-library/react";
import { expect, it } from "vitest";
import { TrainingLoadMeter } from "./TrainingLoadMeter";
import { StrengthProgressChart } from "./StrengthProgressChart";
import { WeeklyVolumeChart } from "./WeeklyVolumeChart";

it("shows a baseline without a misleading zero load", () => {
  render(<TrainingLoadMeter acwr={{ acuteLoad: 0, chronicWeeklyLoad: 0, ratio: 0, zone: "INSUFFICIENT_DATA" }} />);
  expect(screen.getByText("Building baseline")).toBeVisible();
  expect(screen.queryByText("0.00")).toBeNull();
  expect(screen.getByRole("img").children).toHaveLength(18);
});
it("keeps empty weeks inspectable with a finite path", () => {
  const { container } = render(<WeeklyVolumeChart unit="kg" weeks={[{ weekStart: "2026-01-05", totalVolumeKg: 0, workoutCount: 0 }]} />);
  expect(screen.getByText("Wk 1 · 0 kg")).toBeVisible();
  expect(container.querySelector("[data-series=clean]")?.getAttribute("d")).not.toMatch(/NaN|Infinity/);
});
it("draws flagged points without bending the clean line through them", () => {
  const base = { workoutId: "w", workoutTitle: "Push", topWeightKg: null, topReps: null, exerciseVolumeKg: 50, overrideResolution: null };
  const { container } = render(<StrengthProgressChart unit="kg" sessions={[90, 150, 95].map((weight, i) => ({
    ...base, startedAt: `2026-01-0${i + 1}`, bestE1rmKg: weight, anomalous: i === 1,
  }))} />);
  expect(container.querySelectorAll("[data-series=flagged]")).toHaveLength(1);
  expect(container.querySelector("[data-series=clean]")?.getAttribute("d")?.match(/ C /g)).toHaveLength(1);
});
