// Streaming windowed-sinc resampler (Blackman, cutoff 0.95 × output Nyquist). Runs inside the AudioWorklet.
const PHASES = 256

export class Resampler {
  readonly ratio: number
  private readonly hw: number
  private readonly taps: number
  private readonly table: Float32Array
  private buf: Float32Array
  private len: number
  private pos: number

  constructor(inRate: number, outRate = 16000) {
    this.ratio = inRate / outRate
    this.hw = Math.ceil(8 * Math.max(1, this.ratio))
    this.taps = 2 * this.hw
    const fc = 0.475 / Math.max(1, this.ratio) // cycles per input sample
    this.table = new Float32Array(PHASES * this.taps)
    for (let ph = 0; ph < PHASES; ph++) {
      let sum = 0
      const row = ph * this.taps
      for (let k = 0; k < this.taps; k++) {
        const t = k - this.hw + 1 - ph / PHASES // input index minus output position
        const x = 2 * fc * t
        const sinc = x === 0 ? 1 : Math.sin(Math.PI * x) / (Math.PI * x)
        const a = (Math.PI * t) / this.hw
        const win = Math.abs(t) >= this.hw ? 0 : 0.42 + 0.5 * Math.cos(a) + 0.08 * Math.cos(2 * a)
        const h = 2 * fc * sinc * win
        this.table[row + k] = h
        sum += h
      }
      for (let k = 0; k < this.taps; k++) this.table[row + k]! /= sum // unity DC gain per phase
    }
    this.buf = new Float32Array(this.hw + 8192)
    this.len = this.hw // leading zeros so the first output has left taps
    this.pos = this.hw
  }

  /** Max outputs for an input block of n samples. */
  maxOut(n: number) { return Math.ceil(n / this.ratio) + 2 }

  /** Appends input, writes as many outputs as are fully determined, returns the count. */
  process(input: Float32Array, out: Float32Array): number {
    if (this.len + input.length > this.buf.length) {
      const b = new Float32Array((this.len + input.length) * 2)
      b.set(this.buf.subarray(0, this.len))
      this.buf = b
    }
    this.buf.set(input, this.len)
    this.len += input.length
    let n = 0
    const { buf, table, taps, hw } = this
    while (Math.floor(this.pos) + hw < this.len) {
      const i0 = Math.floor(this.pos)
      const row = Math.min(PHASES - 1, Math.round((this.pos - i0) * PHASES)) * taps
      const base = i0 - hw + 1
      let acc = 0
      for (let k = 0; k < taps; k++) acc += buf[base + k]! * table[row + k]!
      out[n++] = acc
      this.pos += this.ratio
    }
    const keep = Math.floor(this.pos) - hw + 1
    if (keep > 0) {
      buf.copyWithin(0, keep, this.len)
      this.len -= keep
      this.pos -= keep
    }
    return n
  }
}
