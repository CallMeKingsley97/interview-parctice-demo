import { describe, expect, it } from "vitest";
import { cueDeck } from "../../src/features/interview/cueCards";

describe("cueDeck", () => {
  it("matches every sample and the preview role", () => {
    expect(cueDeck("TC-01", "Anything")?.id).toBe("rnd");
    expect(cueDeck("TC-02", "Anything")?.id).toBe("delivery");
    expect(cueDeck("TC-03", "Anything")?.id).toBe("data");
    expect(cueDeck("TC-04", "Anything")?.id).toBe("frontend");
    expect(cueDeck("TC-05", "AI Engineer")?.id).toBe("backend");
    expect(cueDeck("TC-06", "")?.id).toBe("ai");
    expect(cueDeck("", "Senior UX Designer")?.id).toBe("ux");
  });

  it("matches a typed title when no sample is selected", () => {
    expect(cueDeck("", "Senior R&D Test Engineer")?.id).toBe("rnd");
    expect(cueDeck("", "Freelance Solution Delivery Partner")?.id).toBe("delivery");
    expect(cueDeck("", "Data Engineer")?.id).toBe("data");
    expect(cueDeck("", "Frontend Engineer")?.id).toBe("frontend");
    expect(cueDeck("", "Senior Backend Engineer")?.id).toBe("backend");
    expect(cueDeck("", "AI Engineer")?.id).toBe("ai");
  });

  it("stays empty when the title is not one of these roles", () => {
    expect(cueDeck("", "")).toBeNull();
    expect(cueDeck("", "Delivery Driver")).toBeNull();
  });
});