import { describe, expect, it } from "vitest";
import { previewPageFrom } from "../../src/state/preview";

describe("previewPageFrom", () => {
  it("keeps the video scene selected while the camera is on", () => {
    expect(previewPageFrom("interview", "", "SPEAKING", true)).toBe("video");
    expect(previewPageFrom("interview", "", "LISTENING", true)).toBe("video");
  });

  it("keeps speaking, listening, and thinking when the camera is off", () => {
    expect(previewPageFrom("interview", "", "SPEAKING", false)).toBe("speaking");
    expect(previewPageFrom("interview", "", "LISTENING")).toBe("listening");
    expect(previewPageFrom("interview", "", "THINKING")).toBe("thinking");
  });
});
