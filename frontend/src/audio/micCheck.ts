const GENERIC_INPUTS = new Set(["default", "communications"]);

export function preferredMicrophoneId(ids: string[], preferred = "", current = ""): string {
  if (preferred && ids.includes(preferred)) return preferred;
  if (current && ids.includes(current)) return current;
  if (ids.includes("default")) return "default";
  return ids.find((id) => id && !GENERIC_INPUTS.has(id)) || ids[0] || "";
}

async function audioInputs(): Promise<MediaDeviceInfo[]> {
  const devices = await navigator.mediaDevices.enumerateDevices();
  return devices.filter((device) => device.kind === "audioinput" && device.deviceId);
}

export async function listMicrophones(): Promise<MediaDeviceInfo[]> {
  if (!navigator.mediaDevices?.enumerateDevices) return [];
  const first = await audioInputs();
  if (first.length > 0) return first;
  // The first enumeration on a fresh page can return nothing until the browser finishes asking the OS.
  await new Promise((resolve) => window.setTimeout(resolve, 200));
  return audioInputs();
}

export function labelsHidden(devices: MediaDeviceInfo[]): boolean {
  return devices.length === 0 || devices.every((device) => !device.label);
}

// Opens the default microphone so the browser will reveal device names, then releases it.
// Call this from a click. A request made while entering the page does not count as a user gesture, so the browser skips the permission prompt.
export async function unlockMicrophones(): Promise<string> {
  if (!navigator.mediaDevices?.getUserMedia) return "k:micUnsupported";
  let stream: MediaStream | null = null;
  try {
    stream = await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
    return "";
  } catch (err) {
    return micErrorText(err);
  } finally {
    stream?.getTracks().forEach((track) => track.stop());
  }
}

export function openMicrophoneConstraint(deviceId: string): MediaTrackConstraints {
  if (!deviceId || GENERIC_INPUTS.has(deviceId)) return {};
  // `exact` rejects Chrome's "default" id and any id captured before permission existed.
  return { deviceId: { ideal: deviceId } };
}

export function micErrorText(err: unknown): string {
  const name = err && typeof err === "object" && "name" in err ? String(err.name) : "";
  if (name === "NotAllowedError" || name === "SecurityError") return "k:micBlocked";
  if (name === "NotFoundError" || name === "OverconstrainedError") return "k:micMissing";
  if (name === "NotSupportedError") return "k:micUnsupported";
  return "k:micFail";
}

export async function runMicCheck(
  deviceId: string,
  onLevel: (rms: number) => void,
  cancelled: () => boolean,
): Promise<{ ok: boolean; deviceId: string; message: string }> {
  let stream: MediaStream | null = null;
  let ctx: AudioContext | null = null;
  let timer = 0;
  try {
    const audio = openMicrophoneConstraint(deviceId);
    stream = await navigator.mediaDevices.getUserMedia({
      audio: Object.keys(audio).length ? audio : true,
      video: false,
    });
    if (cancelled()) return { ok: false, deviceId, message: "" };
    const settings = stream.getAudioTracks()[0]?.getSettings().deviceId || deviceId;
    ctx = new AudioContext();
    await ctx.resume();
    const source = ctx.createMediaStreamSource(stream);
    const analyser = ctx.createAnalyser();
    analyser.fftSize = 1024;
    source.connect(analyser);
    const data = new Uint8Array(analyser.fftSize);
    const started = performance.now();
    let peak = 0;
    let frames = 0;
    await new Promise<void>((resolve) => {
      timer = window.setInterval(() => {
        if (cancelled() || performance.now() - started >= 2000) {
          resolve();
          return;
        }
        analyser.getByteTimeDomainData(data);
        let sum = 0;
        for (let i = 0; i < data.length; i += 1) {
          const sample = (data[i] - 128) / 128;
          sum += sample * sample;
          peak = Math.max(peak, Math.abs(sample));
        }
        onLevel(Math.sqrt(sum / data.length));
        frames += 1;
      }, 50);
    });
    if (cancelled()) return { ok: false, deviceId: settings, message: "" };
    if (frames > 8 && peak >= 0.02) {
      return { ok: true, deviceId: settings, message: "k:micReady" };
    }
    return { ok: false, deviceId: settings, message: "k:micSilent" };
  } catch (err) {
    return { ok: false, deviceId, message: micErrorText(err) };
  } finally {
    window.clearInterval(timer);
    stream?.getTracks().forEach((track) => track.stop());
    ctx?.close().catch(() => undefined);
    onLevel(0);
  }
}
