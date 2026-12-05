/** 与智谱本地提交同一档：音量低于此值视为静音。 */
export const SILENCE_RMS = 0.02;

/** 连续静音多久才把「说完」定在这段静音的起点。 */
export const QUIET_MS = 500;

export const CAPTION_OK_MS = 1500;
export const CAPTION_SLOW_MS = 2500;
export const REPLY_OK_MS = 9000;
export const REPLY_SLOW_MS = 12000;

export type LatencyTone = "ok" | "slow" | "bad";
export type LatencyKind = "caption" | "reply";

export type LatencyClock = {
  voiced: boolean;
  quietMs: number;
  endedAt: number | null;
  captionTaken: boolean;
  replyTaken: boolean;
};

export function freshClock(): LatencyClock {
  return { voiced: false, quietMs: 0, endedAt: null, captionTaken: false, replyTaken: false };
}

export function latencyTone(kind: LatencyKind, ms: number): LatencyTone {
  const ok = kind === "caption" ? CAPTION_OK_MS : REPLY_OK_MS;
  const slow = kind === "caption" ? CAPTION_SLOW_MS : REPLY_SLOW_MS;
  if (ms <= ok) return "ok";
  if (ms <= slow) return "slow";
  return "bad";
}

export function formatLatencySeconds(ms: number): string {
  return (Math.max(0, ms) / 1000).toFixed(1);
}

/**
 * 候选人正在说时记下开口。连续静音达到 QUIET_MS 后，把说完定在静音开始的时刻。
 * 面试官出声期间不调用，避免回声重新计时。
 */
export function noteMic(clock: LatencyClock, rms: number, now: number, frameMs: number): LatencyClock {
  if (rms >= SILENCE_RMS) {
    return { voiced: true, quietMs: 0, endedAt: null, captionTaken: false, replyTaken: false };
  }
  if (!clock.voiced) return clock;
  const quietMs = clock.quietMs + frameMs;
  if (clock.endedAt != null || quietMs < QUIET_MS) return { ...clock, quietMs };
  return { ...clock, quietMs, endedAt: now - quietMs };
}

export function takeCaption(clock: LatencyClock, now: number): { clock: LatencyClock; ms: number | null } {
  const endedAt = clock.endedAt ?? (clock.voiced ? now : null);
  if (endedAt == null || clock.captionTaken) return { clock, ms: null };
  return { clock: { ...clock, endedAt, captionTaken: true }, ms: now - endedAt };
}

export function takeReply(clock: LatencyClock, now: number): { clock: LatencyClock; ms: number | null } {
  if (clock.endedAt == null || clock.replyTaken) return { clock, ms: null };
  return { clock: { ...clock, replyTaken: true }, ms: now - clock.endedAt };
}
