export type Unit = "kg" | "lb";
const poundsPerKg = 2.2046226218;
export const kgToDisplay = (kg: number, unit: Unit) => unit === "lb" ? kg * poundsPerKg : kg;
export const displayToKg = (value: number, unit: Unit) => unit === "lb" ? value / poundsPerKg : value;
const decimal = new Intl.NumberFormat("en", { maximumFractionDigits: 2 });
const compact = new Intl.NumberFormat("en", { notation: "compact", maximumFractionDigits: 1 });
export function formatWeight(kg: number | null, unit: Unit) {
  return kg === null ? "—" : `${decimal.format(kgToDisplay(kg, unit))} ${unit}`;
}
export function formatVolume(kg: number, unit: Unit, short = true) {
  return short ? `${compact.format(kgToDisplay(kg, unit)).toLowerCase()} ${unit}` : formatWeight(kg, unit);
}
export function formatTopSet(weightKg: number | null | undefined, reps: number | null | undefined, unit: Unit) {
  if (weightKg != null && weightKg > 0 && reps != null && reps > 0) return `${formatWeight(weightKg, unit)} × ${reps}`;
  if (weightKg != null && weightKg > 0) return formatWeight(weightKg, unit);
  if (reps != null && reps > 0) return `${reps} reps`;
  return null;
}
export function perSideReps(reps: number | null | undefined): number | null {
  return reps != null && reps > 0 ? Math.max(1, Math.floor(reps / 2)) : null;
}
