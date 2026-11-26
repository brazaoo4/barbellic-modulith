import { expect, it } from "vitest";
import { displayToKg, formatVolume, formatWeight, kgToDisplay } from "./units";
it("round-trips display weights without rounding submitted values", () => {
  expect(displayToKg(kgToDisplay(82.45, "lb"), "lb")).toBeCloseTo(82.45, 9);
  expect(formatWeight(null, "kg")).toBe("—");
  expect(formatVolume(33400, "kg")).toBe("33.4k kg");
  expect(formatVolume(33400, "kg", false)).toBe("33,400 kg");
});
