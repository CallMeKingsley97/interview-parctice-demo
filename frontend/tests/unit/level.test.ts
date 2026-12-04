import { describe, expect, it } from "vitest";
import { heardLevel } from "../../src/audio/level";

describe("heardLevel", () => {
  it("rests below the noise gate", () => {
    expect(heardLevel(0)).toBe(0);
    expect(heardLevel(0.003)).toBe(0);
  });

  it("fills half the ring on a small untreated level", () => {
    expect(heardLevel(0.004)).toBeCloseTo(0.5, 5);
  });

  it("fills the ring once the level reaches a modest peak", () => {
    expect(heardLevel(0.016)).toBe(1);
    expect(heardLevel(0.2)).toBe(1);
  });
});
