export function percentile(xs: readonly number[], q: number): number {
  if (!xs.length) return NaN
  const s = [...xs].sort((a, b) => a - b)
  return s[Math.min(s.length - 1, Math.floor(q * s.length))]!
}

export function summary(xs: readonly number[]) {
  return { n: xs.length, p50: percentile(xs, 0.5), p95: percentile(xs, 0.95), max: xs.length ? Math.max(...xs) : NaN }
}

/** Last-N window for rolling p50/p95 in the debug overlay. */
export class Rolling {
  private readonly xs: number[] = []
  constructor(private readonly n = 100) {}
  push(v: number) { this.xs.push(v); if (this.xs.length > this.n) this.xs.shift() }
  get p50() { return percentile(this.xs, 0.5) }
  get p95() { return percentile(this.xs, 0.95) }
}
