import { expect, it } from "vitest";
import { ACWR_ZONE_META, PROVIDER_META, TREND_META } from "./labels";
it("distinguishes a training baseline from too few exercise sessions", () => {
  expect(ACWR_ZONE_META.INSUFFICIENT_DATA.label).toBe("Building baseline");
  expect(TREND_META.INSUFFICIENT.label).toBe("Need 5+ sessions");
  expect(PROVIDER_META.PROMPT_PACK_ONLY).toBe("Ready to copy");
});
