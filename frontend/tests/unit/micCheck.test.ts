import { describe, expect, it } from "vitest";
import { micErrorText, openMicrophoneConstraint, preferredMicrophoneId } from "../../src/audio/micCheck";

describe("preferredMicrophoneId", () => {
  const ids = ["default", "mic-builtin", "communications"];

  it("follows the system default until a real device has been opened", () => {
    expect(preferredMicrophoneId(ids)).toBe("default");
  });

  it("keeps the microphone that was just opened", () => {
    expect(preferredMicrophoneId(ids, "mic-headset", "mic-builtin")).toBe("mic-builtin");
    expect(preferredMicrophoneId(["mic-headset", "mic-builtin"], "mic-headset", "mic-builtin")).toBe("mic-headset");
  });

  it("falls back to the only listed input", () => {
    expect(preferredMicrophoneId(["default"])).toBe("default");
    expect(preferredMicrophoneId([])).toBe("");
  });
});

describe("micErrorText", () => {
  it("keeps a denied prompt separate from a device that failed to open", () => {
    expect(micErrorText({ name: "NotAllowedError" })).toBe("k:micBlocked");
    expect(micErrorText({ name: "NotSupportedError" })).toBe("k:micUnsupported");
    expect(micErrorText({ name: "NotReadableError" })).toBe("k:micFail");
  });
});

describe("openMicrophoneConstraint", () => {
  it("does not pin the browser default with an exact id", () => {
    expect(openMicrophoneConstraint("")).toEqual({});
    expect(openMicrophoneConstraint("default")).toEqual({});
    expect(openMicrophoneConstraint("mic-builtin")).toEqual({ deviceId: { ideal: "mic-builtin" } });
  });
});
