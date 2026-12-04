import { describe, expect, it } from "vitest";
import { initialLive, reduceEvent } from "../../src/state/reduce";

describe("reduceEvent", () => {
  it("drops an older server sequence", () => {
    const start = { ...initialLive(), lastServerSeq: 4, aiText: "Stay" };
    const next = reduceEvent(start, { type: "AI_TEXT", serverSeq: 4, payload: { text: "Replace", kind: "QUESTION" } });
    expect(next.aiText).toBe("Stay");
  });

  it("keeps earlier lines when the interviewer says the next sentence", () => {
    const start = reduceEvent(
      { ...initialLive(), lastServerSeq: 1 },
      { type: "USER_TRANSCRIPT", serverSeq: 2, payload: { text: "Earlier answer", final: true } },
    );
    const next = reduceEvent(start, {
      type: "AI_TEXT",
      serverSeq: 3,
      turnId: "turn-2",
      payload: { text: "Next question", kind: "QUESTION" },
    });
    expect(next.lines.map((line) => line.text)).toEqual(["Earlier answer", "Next question"]);
    expect(next.userText).toBe("Earlier answer");
  });

  it("updates the open candidate line until it is final", () => {
    const partial = reduceEvent(initialLive(), {
      type: "USER_TRANSCRIPT",
      serverSeq: 1,
      turnId: "turn-1",
      payload: { text: "I would", final: false },
    });
    const final = reduceEvent(partial, {
      type: "USER_TRANSCRIPT",
      serverSeq: 2,
      turnId: "turn-1",
      payload: { text: "I would retry with backoff.", final: true },
    });
    expect(final.lines).toHaveLength(1);
    expect(final.lines[0]).toMatchObject({ role: "user", text: "I would retry with backoff.", final: true });
  });

  it("does not repeat a sentence delivered as both text and question", () => {
    const said = reduceEvent(initialLive(), {
      type: "AI_TEXT",
      serverSeq: 1,
      turnId: "turn-1",
      payload: { text: "How would you retry a failed charge?", kind: "QUESTION" },
    });
    const next = reduceEvent(said, {
      type: "QUESTION",
      serverSeq: 2,
      turnId: "turn-1",
      payload: { text: "How would you retry a failed charge?", kind: "QUESTION", slotNo: 1, totalSlots: 4, questionType: "TECHNICAL", followUpCount: 0 },
    });
    expect(next.lines).toHaveLength(1);
    expect(next.aiText).toBe("How would you retry a failed charge?");
  });

  it("merges a later Chinese gloss onto the same interviewer sentence", () => {
    const said = reduceEvent(initialLive(), {
      type: "AI_TEXT",
      serverSeq: 1,
      turnId: "turn-1",
      payload: { text: "How would you retry a failed charge?", kind: "QUESTION" },
    });
    const next = reduceEvent(said, {
      type: "QUESTION",
      serverSeq: 2,
      turnId: "turn-1",
      payload: {
        text: "How would you retry a failed charge?",
        kind: "QUESTION",
        referenceZh: "计费失败时你会怎么重试？",
        slotNo: 1,
        totalSlots: 4,
        questionType: "TECHNICAL",
        followUpCount: 0,
      },
    });
    expect(next.lines).toHaveLength(1);
    expect(next.lines[0].referenceZh).toBe("计费失败时你会怎么重试？");
  });

  it("replaces the Chinese gloss when the same turn is rewritten", () => {
    const said = reduceEvent(initialLive(), {
      type: "AI_TEXT",
      serverSeq: 1,
      turnId: "turn-1",
      payload: { text: "First", kind: "QUESTION", referenceZh: "第一句" },
    });
    const next = reduceEvent(said, {
      type: "AI_TEXT",
      serverSeq: 2,
      turnId: "turn-1",
      payload: { text: "Second", kind: "QUESTION", referenceZh: "第二句" },
    });
    expect(next.lines[0]).toMatchObject({ text: "Second", referenceZh: "第二句" });
  });

  it("keeps the question number on a follow-up", () => {
    const start = { ...initialLive(), slotNo: 2, totalSlots: 4, questionType: "BEHAVIOURAL" as const };
    const next = reduceEvent(start, {
      type: "QUESTION",
      payload: { slotNo: 2, totalSlots: 4, questionType: "BEHAVIOURAL", followUpCount: 1, kind: "FOLLOW_UP", text: "What did you do?" },
    });
    expect(next.slotNo).toBe(2);
    expect(next.followUpCount).toBe(1);
    expect(next.turnKind).toBe("FOLLOW_UP");
  });

  it("shrinks the progress when the closing line names the asked slot", () => {
    const start = { ...initialLive(), slotNo: 2, totalSlots: 4, lastServerSeq: 1 };
    const next = reduceEvent(start, {
      type: "AI_TEXT",
      serverSeq: 2,
      payload: { text: "That concludes the interview.", kind: "CLOSING", slotNo: 2, totalSlots: 2 },
    });
    expect(next.slotNo).toBe(2);
    expect(next.totalSlots).toBe(2);
    expect(next.turnKind).toBe("CLOSING");
  });

  it("lets the latest speech mode replace the requested one", () => {
    const next = reduceEvent(initialLive(), {
      type: "SPEECH_MODE",
      serverSeq: 1,
      payload: { mode: "B1", reason: "fallback", requestedMode: "B2" },
    });
    expect(next.speechMode).toBe("B1");
    expect(next.speechModeReason).toBe("fallback");
  });
});
