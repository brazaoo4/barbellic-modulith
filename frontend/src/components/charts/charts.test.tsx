import { fireEvent, render, screen } from "@testing-library/react";
import { expect, it, vi } from "vitest";
import { TrackedLiftsCard } from "@/components/dashboard/TrackedLiftsCard";
import { TrainingLoadMeter } from "./TrainingLoadMeter";
import { StrengthProgressChart } from "./StrengthProgressChart";
import { WeeklyVolumeChart } from "./WeeklyVolumeChart";

it("shows a baseline without a misleading zero load", () => {
  render(<TrainingLoadMeter acwr={{ acuteLoad: 0, chronicWeeklyLoad: 0, ratio: 0, zone: "INSUFFICIENT_DATA" }} />);
  expect(screen.getByText("Building baseline")).toBeVisible();
  expect(screen.queryByText("0.00")).toBeNull();
  expect(screen.getByRole("img").children).toHaveLength(18);
});
it("keeps empty weeks inspectable with a finite path and switches ranges without UTC label", () => {
  const onRangeChange = vi.fn();
  const { container } = render(
    <WeeklyVolumeChart
      unit="kg"
      range="12"
      onRangeChange={onRangeChange}
      weeks={[{ weekStart: "2026-01-05", totalVolumeKg: 0, workoutCount: 0 }]}
    />
  );
  expect(screen.getByRole("heading", { name: "Weekly Volume" })).toBeVisible();
  expect(screen.queryByText("UTC weeks")).toBeNull();
  expect(screen.getByText("Jan 5 · 0 kg")).toBeVisible();
  expect(container.querySelector("[data-series=clean]")?.getAttribute("d")).not.toMatch(/NaN|Infinity/);
  fireEvent.click(screen.getByRole("radio", { name: "6m" }));
  expect(onRangeChange).toHaveBeenCalledWith("26");
});
it("draws flagged points without bending the clean line through them", () => {
  const base = { workoutId: "w", workoutTitle: "Push", topWeightKg: null, topReps: null, exerciseVolumeKg: 50, overrideResolution: null };
  const { container } = render(<StrengthProgressChart unit="kg" sessions={[90, 150, 95].map((weight, i) => ({
    ...base, startedAt: `2026-01-0${i + 1}`, bestE1rmKg: weight, anomalous: i === 1,
  }))} />);
  expect(container.querySelectorAll("[data-series=flagged]")).toHaveLength(1);
  expect(container.querySelector("[data-series=clean]")?.getAttribute("d")?.match(/ C /g)).toHaveLength(1);
});
it("defaults Lift Progress to Top weight and supports switching metrics", () => {
  const sessions = [80, 140, 85].map((weight, i) => ({
    workoutId: `w-${i}`,
    workoutTitle: "Bench",
    startedAt: `2026-01-0${i + 1}`,
    bestE1rmKg: weight * 1.2,
    topWeightKg: weight,
    topReps: 8,
    exerciseVolumeKg: 1200 + i * 100,
    anomalous: i === 1,
    overrideResolution: null,
  }));
  render(<StrengthProgressChart unit="kg" sessions={sessions} />);
  expect(screen.getByRole("radio", { name: "Top weight" })).toBeChecked();
  expect(screen.getByText(/85 kg × 8/)).toBeVisible();
  fireEvent.click(screen.getByRole("radio", { name: "Est. 1RM" }));
  expect(screen.getByText(/102 kg est\. 1RM/)).toBeVisible();
});
it("paginates and searches tracked lifts while prioritizing last weight and reps", () => {
  const exercises = Array.from({ length: 8 }, (_, i) => ({
    exerciseId: `ex-${i}`,
    exerciseTitle: i === 7 ? "Back Squat" : `Exercise ${i + 1}`,
    bestE1rmKg: 100 + i,
    trend: "GAINING" as const,
    suggestedNextWeightKg: 90,
    lastTopWeightKg: 80 + i,
    lastTopReps: 6,
    updatedAt: "2026-11-24T09:00:00Z",
  }));
  render(<TrackedLiftsCard exercises={exercises} unit="kg" />);
  expect(screen.getByText("Showing 1–6 of 8")).toBeVisible();
  expect(screen.getByText(/Last 80 kg × 6 · Next 90 kg/)).toBeVisible();
  expect(screen.queryByText("Back Squat")).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: "Next" }));
  expect(screen.getByText("Showing 7–8 of 8")).toBeVisible();
  expect(screen.getByText("Back Squat")).toBeVisible();
  fireEvent.change(screen.getByRole("searchbox", { name: "Search tracked lifts" }), { target: { value: "squat" } });
  expect(screen.getByText("Showing 1–1 of 1")).toBeVisible();
  expect(screen.getByText("Back Squat")).toBeVisible();
  expect(screen.queryByText("Exercise 1")).toBeNull();
});
