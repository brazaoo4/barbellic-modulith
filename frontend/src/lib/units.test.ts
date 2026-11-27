import { expect, it } from "vitest";
import { displayToKg, formatTopSet, formatVolume, formatWeight, kgToDisplay } from "./units";
it("round-trips display weights without rounding submitted values", () => {
  expect(displayToKg(kgToDisplay(82.45, "lb"), "lb")).toBeCloseTo(82.45, 9);
  expect(formatWeight(null, "kg")).toBe("—");
  expect(formatVolume(33400, "kg")).toBe("33.4k kg");
  expect(formatVolume(33400, "kg", false)).toBe("33,400 kg");
});
it("formats top set weight and reps with bodyweight and missing fallbacks", () => {
  expect(formatTopSet(100, 5, "kg")).toBe("100 kg × 5");
  expect(formatTopSet(100, 5, "lb")).toBe("220.46 lb × 5");
  expect(formatTopSet(80, null, "kg")).toBe("80 kg");
  expect(formatTopSet(0, 12, "kg")).toBe("12 reps");
  expect(formatTopSet(null, null, "kg")).toBeNull();
});
