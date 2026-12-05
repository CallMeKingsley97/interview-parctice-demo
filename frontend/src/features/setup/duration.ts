/** 与后端 SessionDuration 的 1 到 60 分钟保持一致。 */
export const DURATION_MIN = 1;
export const DURATION_MAX = 60;
export const DURATION_DEFAULT = 15;

export function isDurationMinutes(value: number): boolean {
  return Number.isInteger(value) && value >= DURATION_MIN && value <= DURATION_MAX;
}
