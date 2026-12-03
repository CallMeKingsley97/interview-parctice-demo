import { openMicrophoneConstraint } from "./micCheck";

export async function startCapture(
  ctx: AudioContext,
  deviceId: string,
  onFrame: (pcm: ArrayBuffer, rms: number) => void,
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
  node.port.onmessage = (event: MessageEvent<{ pcm: ArrayBuffer; rms: number }>) => {
    onFrame(event.data.pcm, event.data.rms);
  };
  return {
    stream,
    stop() {
      node.port.onmessage = null;
      node.disconnect();
      silent.disconnect();
      source.disconnect();
      stream.getTracks().forEach((track) => track.stop());
    },
  };
}
