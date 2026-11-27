import type { ExerciseSessionPoint, TrendStatus } from "@/lib/api/types";
import { formatWeight, type Unit } from "@/lib/units";

export type TrendExplanation = {
  summary: string;
  detail: string;
};

type Driver = "fewer_reps" | "more_reps" | "lighter" | "heavier" | null;

function avg(values: number[]) {
  return values.reduce((sum, n) => sum + n, 0) / values.length;
}

function detectDriver(earlier: ExerciseSessionPoint[], latest: ExerciseSessionPoint[]): Driver {
  const all = [...earlier, ...latest];
  if (!all.every((s) => s.topWeightKg != null && s.topReps != null)) return null;
  const w1 = avg(earlier.map((s) => s.topWeightKg!));
  const w2 = avg(latest.map((s) => s.topWeightKg!));
  const r1 = avg(earlier.map((s) => s.topReps!));
  const r2 = avg(latest.map((s) => s.topReps!));
  if (Math.abs(w2 - w1) < 0.01) {
    if (r2 < r1 - 0.05) return "fewer_reps";
    if (r2 > r1 + 0.05) return "more_reps";
    return null;
  }
  return w2 < w1 ? "lighter" : "heavier";
}

export function describeTrend(
  trend: TrendStatus,
  cleanSessions: ExerciseSessionPoint[],
  unit: Unit,
  unilateral = false,
): TrendExplanation {
  const e1rmSessions = cleanSessions.filter((s) => s.bestE1rmKg !== null);

  if (trend === "INSUFFICIENT") {
    return {
      summary: `${e1rmSessions.length} of 5 sessions logged`,
      detail: unilateral
        ? "Log at least 5 sessions with working sets of 2–24 combined reps (1–12 per side) so Barbellic can spot your strength trend."
        : "Log at least 5 sessions with working sets of 1–12 reps so Barbellic can spot your strength trend.",
    };
  }

  const fallbackDetail =
    "Compares your recent sessions across your last 5 workouts. Changes past 1% mark a lift as Gaining or Slipping.";

  if (e1rmSessions.length < 5) {
    return {
      summary: "Based on your last 5 sessions",
      detail: fallbackDetail,
    };
  }

  const recent = e1rmSessions.slice(-5);
  const earlier = recent.slice(0, 2);
  const latest = recent.slice(3, 5);
  const firstAvg = avg(earlier.map((s) => s.bestE1rmKg!));
  const secondAvg = avg(latest.map((s) => s.bestE1rmKg!));

  if (firstAvg <= 0) {
    return {
      summary: "Based on your last 5 sessions",
      detail: fallbackDetail,
    };
  }

  const changePct = ((secondAvg - firstAvg) / firstAvg) * 100;
  const absPct = Math.abs(changePct).toFixed(1);
  const driver = detectDriver(earlier, latest);

  let summary: string;
  if (trend === "DECLINING") {
    summary =
      driver === "fewer_reps"
        ? "Fewer reps at the same weight lately"
        : driver === "lighter"
          ? "Lifting lighter over your last 5 sessions"
          : `Down ${absPct}% across your last 5 sessions`;
  } else if (trend === "GAINING") {
    summary =
      driver === "more_reps"
        ? "Hitting more reps at the same weight"
        : driver === "heavier"
          ? "Lifting heavier over your last 5 sessions"
          : `Up ${absPct}% across your last 5 sessions`;
  } else {
    summary = "Holding steady over your last 5 sessions";
  }

  const detail =
    Math.abs(changePct) > 0.05
      ? `Over your last 5 sessions, your estimated strength moved ${changePct > 0 ? "up" : "down"} ${absPct}% (from ${formatWeight(firstAvg, unit)} to ${formatWeight(secondAvg, unit)} est. 1RM). Changes past 1% mark a lift as Gaining or Slipping.`
      : `Over your last 5 sessions, your estimated strength stayed level around ${formatWeight(secondAvg, unit)} est. 1RM. Changes past 1% mark a lift as Gaining or Slipping.`;

  return { summary, detail };
}

export function describeNextTarget(trend: TrendStatus | null | undefined, hasTarget: boolean): string | null {
  if (!hasTarget) return null;
  if (trend === "DECLINING") return "Lighter target to help you recover";
  if (trend === "PLATEAU") return "Hold weight and aim for more reps";
  return "Based on your last working set";
}
