import { openMicrophoneConstraint } from "./micCheck";

const RAW_METER = {
  channelCount: 1,
  echoCancellation: false,
  noiseSuppression: false,
  autoGainControl: false,
};

function louder(samples: Float32Array): number {
  let sum = 0;
  let peak = 0;
  for (let i = 0; i < samples.length; i += 1) {
    const sample = samples[i];
    sum += sample * sample;
    const abs = sample < 0 ? -sample : sample;
    if (abs > peak) peak = abs;
  }
  return Math.max(Math.sqrt(sum / samples.length), peak * 0.5);
}

async function openRawMeter(ctx: AudioContext, deviceId: string, onLevel: (level: number) => void): Promise<() => void> {
  const preferred = { ...openMicrophoneConstraint(deviceId), ...RAW_METER };
  let stream: MediaStream;
  try {
    stream = await navigator.mediaDevices.getUserMedia({ audio: preferred, video: false });
  } catch {
    stream = await navigator.mediaDevices.getUserMedia({ audio: RAW_METER, video: false });
  }
  const source = ctx.createMediaStreamSource(stream);
  const analyser = ctx.createAnalyser();
  analyser.fftSize = 512;
  source.connect(analyser);
  const data = new Float32Array(analyser.fftSize);
  const timer = window.setInterval(() => {
    analyser.getFloatTimeDomainData(data);
    onLevel(louder(data));
  }, 32);
  return () => {
    window.clearInterval(timer);
    source.disconnect();
    stream.getTracks().forEach((track) => track.stop());
  };
}

export async function startCapture(
  ctx: AudioContext,
  deviceId: string,
  onFrame: (pcm: ArrayBuffer, rms: number) => void,
  onLevel?: (level: number) => void,
): Promise<{ stream: MediaStream; stop: () => void }> {
  const stream = await navigator.mediaDevices.getUserMedia({
    audio: {
      ...openMicrophoneConstraint(deviceId),
      channelCount: 1,
      echoCancellation: true,
      noiseSuppression: true,
      autoGainControl: true,
    },
    video: false,
  });
  await ctx.audioWorklet.addModule("/pcm-worklet.js");
  const source = ctx.createMediaStreamSource(stream);
  const node = new AudioWorkletNode(ctx, "pcm-downsampler");
  const silent = ctx.createGain();
  silent.gain.value = 0;
  source.connect(node);
  node.connect(silent);
  silent.connect(ctx.destination);
  let stopMeter = () => {};
  let meterOpen = false;
  if (onLevel) {
    try {
      stopMeter = await openRawMeter(ctx, deviceId, onLevel);
      meterOpen = true;
    } catch {
      meterOpen = false;
    }
  }
  node.port.onmessage = (event: MessageEvent<{ pcm: ArrayBuffer; rms: number }>) => {
    onFrame(event.data.pcm, event.data.rms);
    if (onLevel && !meterOpen) onLevel(event.data.rms);
  };
  return {
    stream,
    stop() {
      stopMeter();
      node.port.onmessage = null;
      node.disconnect();
      silent.disconnect();
      source.disconnect();
      stream.getTracks().forEach((track) => track.stop());
    },
  };
}
