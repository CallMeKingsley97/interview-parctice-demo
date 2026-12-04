class PcmDownsampler extends AudioWorkletProcessor {
  constructor() {
    super();
    this.step = sampleRate / 16000;
    this.pending = new Float32Array(0);
    this.cursor = 0;
    this.frame = new Float32Array(640);
    this.frameFill = 0;
  }

  process(inputs) {
    const channel = inputs[0] && inputs[0][0];
    if (!channel || channel.length === 0) return true;

    const merged = new Float32Array(this.pending.length + channel.length);
    merged.set(this.pending, 0);
    merged.set(channel, this.pending.length);

    let cursor = this.cursor;
    while (cursor + 1 < merged.length) {
      const index = Math.floor(cursor);
      const fraction = cursor - index;
      const sample = merged[index] * (1 - fraction) + merged[index + 1] * fraction;
      this.frame[this.frameFill] = Math.max(-1, Math.min(1, sample));
      this.frameFill += 1;
      if (this.frameFill === 640) this.emit();
      cursor += this.step;
    }

    const consumed = Math.floor(cursor);
    this.pending = new Float32Array(merged.subarray(consumed));
    this.cursor = cursor - consumed;
    return true;
  }

  emit() {
    const pcm = new ArrayBuffer(1280);
    const view = new DataView(pcm);
    let sum = 0;
    for (let i = 0; i < 640; i += 1) {
      const sample = this.frame[i];
      sum += sample * sample;
      let value = Math.round(sample * 32767);
      if (value > 32767) value = 32767;
      if (value < -32768) value = -32768;
      view.setInt16(i * 2, value, true);
    }
    const rms = Math.sqrt(sum / 640);
    this.port.postMessage({ pcm, rms }, [pcm]);
    this.frameFill = 0;
  }
}

registerProcessor("pcm-downsampler", PcmDownsampler);
