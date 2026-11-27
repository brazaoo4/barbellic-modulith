import { expect, it } from "vitest";
import type { ExerciseSessionPoint } from "./api/types";
import { describeNextTarget, describeTrend } from "./trend";

function session(
  bestE1rmKg: number | null,
  topWeightKg: number | null = 120,
  topReps: number | null = 8,
): ExerciseSessionPoint {
  return {
    workoutId: "w",
    workoutTitle: "Push",
    startedAt: "2026-11-01T10:00:00Z",
    bestE1rmKg,
    topWeightKg,
    topReps,
    exerciseVolumeKg: 2400,
    anomalous: false,
    overrideResolution: null,
  };
}

it("explains Slipping naturally when top weight stays flat but reps drop", () => {
  const sessions = [
    session(154.29, 120, 9),
    session(154.29, 120, 9),
    session(154.29, 120, 9),
    session(148.97, 120, 8),
    session(148.97, 120, 8),
  ];
  const info = describeTrend("DECLINING", sessions, "kg");
  expect(info.summary).toBe("Fewer reps at the same weight lately");
  expect(info.detail).toContain("down 3.4%");
  expect(info.detail).toContain("154.29 kg to 148.97 kg");
  expect(describeNextTarget("DECLINING", true)).toBe("Lighter target to help you recover");
});

it("explains Gaining, Steady, Insufficient, and short-list fallbacks naturally", () => {
  const gaining = [
    session(100, 87.5, 5),
    session(100, 87.5, 5),
    session(103, 90, 5),
    session(109, 95, 5),
    session(113, 100, 5),
  ];
  expect(describeTrend("GAINING", gaining, "kg").summary).toBe("Lifting heavier over your last 5 sessions");
  expect(describeNextTarget("GAINING", true)).toBe("Based on your last working set");

  const moreReps = [
    session(100, 90, 6),
    session(100, 90, 6),
    session(103, 90, 7),
    session(107, 90, 8),
    session(107, 90, 8),
  ];
  expect(describeTrend("GAINING", moreReps, "kg").summary).toBe("Hitting more reps at the same weight");

  const steady = [
    session(100, 90, 5),
    session(100, 90, 5),
    session(120, 105, 5),
    session(100.5, 90, 5),
    session(100.5, 90, 5),
  ];
  expect(describeTrend("PLATEAU", steady, "kg").summary).toBe("Holding steady over your last 5 sessions");
  expect(describeNextTarget("PLATEAU", true)).toBe("Hold weight and aim for more reps");

  expect(describeTrend("INSUFFICIENT", gaining.slice(0, 3), "kg").summary).toBe("3 of 5 sessions logged");
  expect(describeTrend("INSUFFICIENT", gaining.slice(0, 3), "kg", true).detail).toContain("1–12 per side");
  expect(describeTrend("DECLINING", gaining.slice(0, 3), "kg").summary).toBe("Based on your last 5 sessions");
  expect(describeNextTarget("GAINING", false)).toBeNull();
});
