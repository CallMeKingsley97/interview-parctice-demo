import { describe, expect, it } from "vitest";
import { freshClock, formatLatencySeconds, latencyTone, noteMic, takeCaption, takeReply } from "../../src/state/latency";

describe("latency", () => {
  it("marks the end at the start of a 500ms quiet stretch", () => {
    let clock = freshClock();
    clock = noteMic(clock, 0.05, 1000, 40);
    clock = noteMic(clock, 0.01, 1400, 40);
    clock = noteMic(clock, 0.01, 1540, 460);
    expect(clock.endedAt).toBe(1040);
  });

  it("ignores quiet audio until the candidate has spoken", () => {
    const clock = noteMic(freshClock(), 0.01, 2000, 500);
    expect(clock.endedAt).toBeNull();
    expect(takeCaption(clock, 2500).ms).toBeNull();
  });

  it("records caption once, then reply from the same end", () => {
    const ended = noteMic(noteMic(freshClock(), 0.05, 1000, 40), 0.01, 1600, 500);
    const caption = takeCaption(ended, 2500);
    const again = takeCaption(caption.clock, 2600);
    const reply = takeReply(caption.clock, 8000);
    expect(caption.ms).toBe(1400);
    expect(again.ms).toBeNull();
    expect(reply.ms).toBe(6900);
  });

  it("colors caption and reply on different budgets", () => {
    expect(latencyTone("caption", 900)).toBe("ok");
    expect(latencyTone("caption", 2000)).toBe("slow");
    expect(latencyTone("caption", 2700)).toBe("bad");
    expect(latencyTone("reply", 7400)).toBe("ok");
    expect(latencyTone("reply", 10000)).toBe("slow");
    expect(latencyTone("reply", 13000)).toBe("bad");
    expect(formatLatencySeconds(935)).toBe("0.9");
  });
});
