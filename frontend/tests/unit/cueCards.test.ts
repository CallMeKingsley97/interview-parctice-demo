import { describe, expect, it } from "vitest";
import { cueDeck, groupPrompts, type CueDeck } from "../../src/features/interview/cueCards";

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

  it("gives every role a three-beat introduction and an answer outline on every prompt", () => {
    const decks = [
      cueDeck("TC-01", ""),
      cueDeck("TC-02", ""),
      cueDeck("TC-03", ""),
      cueDeck("TC-04", ""),
      cueDeck("TC-05", ""),
      cueDeck("TC-06", ""),
      cueDeck("", "Senior UX Designer"),
    ];
    const openings = new Set<string>();
    for (const deck of decks) {
      expect(deck).not.toBeNull();
      expectOutline(deck as CueDeck);
      openings.add(deck?.intro[0].zh ?? "");
    }
    expect(openings.size).toBe(decks.length);
    const frontend = cueDeck("TC-04", "");
    expect(frontend?.intro[2].zh).toContain("CMS");
    expect(frontend?.intro[2].en).toContain("WordPress");
  });
});

function expectOutline(deck: CueDeck) {
  expect(deck.intro).toHaveLength(3);
  expect(deck.intro.some((beat) => beat.zh.includes("留空"))).toBe(true);
  expect(deck.intro.some((beat) => beat.en.toLowerCase().includes("blank"))).toBe(true);
  const grouped = groupPrompts(deck.prompts);
  expect(grouped.behavioural.length).toBeGreaterThan(0);
  expect(grouped.technical.length).toBeGreaterThan(0);
  for (const prompt of grouped.behavioural) {
    expect(prompt.answer.zh).toContain("情境：");
    expect(prompt.answer.zh).toContain("结果：");
    expect(prompt.answer.en).toContain("Situation:");
    expect(prompt.answer.en).toContain("Result:");
  }
  for (const prompt of grouped.technical) {
    expect(prompt.answer.zh).toContain("结论：");
    expect(prompt.answer.zh).toContain("取舍：");
    expect(prompt.answer.en).toContain("Conclusion:");
    expect(prompt.answer.en).toContain("Tradeoff:");
  }
}