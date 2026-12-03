export async function listMicrophones(): Promise<MediaDeviceInfo[]> {
  if (!navigator.mediaDevices?.enumerateDevices) return [];
  const devices = await navigator.mediaDevices.enumerateDevices();
  return devices.filter((device) => device.kind === "audioinput");
}

export function micErrorText(err: unknown): string {
  const name = err && typeof err === "object" && "name" in err ? String(err.name) : "";
  if (name === "NotAllowedError" || name === "SecurityError") {
    return "k:micBlocked";
  }
  if (name === "NotFoundError") return "k:micMissing";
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
    stream = await navigator.mediaDevices.getUserMedia({
      audio: deviceId ? { deviceId: { exact: deviceId } } : true,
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
