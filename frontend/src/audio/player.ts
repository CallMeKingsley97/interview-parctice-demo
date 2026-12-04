function b64ToFloat(b64: string): Float32Array {
  if (!b64) return new Float32Array();
  const binary = atob(b64);
  const length = binary.length >> 1;
  const out = new Float32Array(length);
  for (let i = 0; i < length; i += 1) {
    const lo = binary.charCodeAt(i * 2);
    const hi = binary.charCodeAt(i * 2 + 1);
    let value = lo | (hi << 8);
    if (value & 0x8000) value -= 0x10000;
    out[i] = value / 32768;
  }
  return out;
}

export class PlayerQueue {
  private ctx: AudioContext | null = null;
  private gain: GainNode | null = null;
  private playTime = 0;
  private sources: AudioBufferSourceNode[] = [];
  private pending = new Map<number, Float32Array>();
  private expected = 0;
  private gapSince = 0;
  private playTurn: string | null = null;
  private cancelledTurn: string | null = null;
  lastPlayedAudioSeq = -1;
  onPlaybackDone: ((turnId: string) => void) | null = null;
  private begun = new Set<string>();
  private releaseTurn: string | null = null;
  private releaseAfterSeq = -1;
  private released = new Set<string>();

  attach(ctx: AudioContext) {
    this.ctx = ctx;
    this.gain = ctx.createGain();
    this.gain.connect(ctx.destination);
    this.playTime = ctx.currentTime;
  }

  get idle() {
    return this.sources.length === 0;
  }

  beginTurn(turnId: string) {
    if (!turnId || this.begun.has(turnId)) return;
    this.stop(false);
    this.begun.add(turnId);
    this.playTurn = turnId;
    this.cancelledTurn = null;
    this.releaseTurn = null;
    this.releaseAfterSeq = -1;
    this.expected = 0;
    this.pending.clear();
    this.gapSince = 0;
    this.lastPlayedAudioSeq = -1;
  }

  endTurn(cancelled: boolean, lastSeq = -1) {
    if (cancelled) {
      this.releaseTurn = null;
      this.stop(true);
      return;
    }
    this.releaseTurn = this.playTurn;
    this.releaseAfterSeq = lastSeq;
    this.maybeRelease();
  }

  pushChunk(message: { turnId?: string; seq?: number; encoding?: string; dataBase64?: string }) {
    if (message.encoding && message.encoding !== "PCM_S16LE") return "bad-encoding" as const;
    if (typeof message.seq !== "number" || !message.turnId) return "ignore" as const;
    if (!this.playTurn) this.beginTurn(message.turnId);
    if (message.turnId !== this.playTurn || this.cancelledTurn === message.turnId) return "drop" as const;
    if (message.seq < this.expected) return "drop" as const;
    this.pending.set(message.seq, b64ToFloat(message.dataBase64 || ""));
    this.flush(message.turnId);
    return "ok" as const;
  }

  stop(cancelTurn: boolean) {
    if (cancelTurn) this.cancelledTurn = this.playTurn;
    this.sources.forEach((source) => {
      source.onended = null;
      try {
        source.stop();
      } catch {
        /* already stopped */
      }
    });
    this.sources = [];
    this.pending.clear();
    this.expected = 0;
    this.gapSince = 0;
    if (this.ctx) this.playTime = this.ctx.currentTime;
  }

  close() {
    this.stop(false);
    this.ctx = null;
    this.gain = null;
    this.begun.clear();
    this.playTurn = null;
  }

  private flush(turnId: string) {
    while (this.pending.has(this.expected)) {
      const samples = this.pending.get(this.expected);
      this.pending.delete(this.expected);
      if (samples && samples.length) this.schedule(turnId, this.expected, samples);
      this.expected += 1;
      this.gapSince = 0;
    }
    this.maybeRelease();
    if (!this.pending.size) return;
    const oldest = Math.min(...this.pending.keys());
    if (!this.gapSince) this.gapSince = performance.now();
    if (oldest > this.expected && performance.now() - this.gapSince > 300) {
      this.expected = oldest;
      this.gapSince = 0;
      this.flush(turnId);
    }
  }

  private schedule(turnId: string, seq: number, samples: Float32Array) {
    if (!this.ctx || !this.gain || turnId !== this.playTurn) return;
    const buffer = this.ctx.createBuffer(1, samples.length, 16000);
    const channel = new Float32Array(samples.length);
    channel.set(samples);
    buffer.copyToChannel(channel, 0);
    const source = this.ctx.createBufferSource();
    source.buffer = buffer;
    source.connect(this.gain);
    const now = this.ctx.currentTime;
    if (this.playTime < now + 0.02) this.playTime = now + 0.05;
    source.start(this.playTime);
    this.playTime += buffer.duration;
    this.sources.push(source);
    source.onended = () => {
      this.sources = this.sources.filter((item) => item !== source);
      this.maybeRelease();
    };
    if (seq > this.lastPlayedAudioSeq) this.lastPlayedAudioSeq = seq;
  }

  private maybeRelease() {
    const turnId = this.releaseTurn;
    if (!turnId || turnId !== this.playTurn || this.released.has(turnId)) return;
    if (this.expected <= this.releaseAfterSeq) return;
    if (this.pending.size > 0 || this.sources.length > 0) return;
    if (this.ctx && this.playTime > this.ctx.currentTime + 0.02) return;
    this.releaseTurn = null;
    this.released.add(turnId);
    this.onPlaybackDone?.(turnId);
  }
}
