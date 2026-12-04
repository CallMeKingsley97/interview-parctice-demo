// Maps an unprocessed mic level (the louder of RMS and half the peak) onto the ring.
// 0.004 rests at silence. 0.016, a modest untreated peak, fills the ring.
export function heardLevel(level: number): number {
  if (level < 0.004) return 0;
  return Math.min(1, Math.sqrt(level / 0.016));
}
