// Whisper 80-bin log-mel, bit-compatible (to float32 rounding) with faster-whisper FeatureExtractor(padding=0),
// which is what Hisnlabs/tajweed-v2 was trained and evaluated with.
const SR = 16000
const N_FFT = 400 // not a power of two: Whisper's mel filters are defined on 201 bins, so no zero-padding to 512
const HOP = 160
const N_BINS = N_FFT / 2 + 1
export const N_MELS = 80
const CACHE_FRAMES = 1024 // 10 s of frames; windows are ≤ 1.6 s

/** Mixed-radix complex FFT for a fixed size (400 = 4·4·5·5). */
class Fft {
  private readonly cos: Float64Array
  private readonly sin: Float64Array
  private readonly factors: number[] = []
  private readonly tr = new Float64Array(8)
  private readonly ti = new Float64Array(8)
  constructor(private readonly n: number) {
    for (let m = n, p = 4; m > 1; ) {
      while (m % p) p = p === 4 ? 2 : p + (p === 2 ? 1 : 2)
      this.factors.push(p)
      m /= p
    }
    this.cos = new Float64Array(n)
    this.sin = new Float64Array(n)
    for (let k = 0; k < n; k++) {
      this.cos[k] = Math.cos((-2 * Math.PI * k) / n)
      this.sin[k] = Math.sin((-2 * Math.PI * k) / n)
    }
  }
  run(inRe: Float64Array, outRe: Float64Array, outIm: Float64Array) {
    this.rec(inRe, 0, 1, this.n, outRe, outIm, 0, 0)
  }
  // Decimation in time: X[k + m·q] = Σ_r W_n^{r(k+m·q)} · FFT_m(x[r::p])[k]
  private rec(x: Float64Array, off: number, stride: number, n: number, re: Float64Array, im: Float64Array, o: number, fi: number) {
    if (n === 1) { re[o] = x[off]!; im[o] = 0; return }
    const p = this.factors[fi]!, m = n / p, scale = this.n / n
    for (let r = 0; r < p; r++) this.rec(x, off + r * stride, stride * p, m, re, im, o + r * m, fi + 1)
    const { tr, ti } = this
    for (let k = 0; k < m; k++) {
      for (let r = 0; r < p; r++) { tr[r] = re[o + r * m + k]!; ti[r] = im[o + r * m + k]! }
      for (let q = 0; q < p; q++) {
        let sr = 0, si = 0
        for (let r = 0; r < p; r++) {
          const e = ((r * (k + m * q)) % n) * scale
          const c = this.cos[e]!, s = this.sin[e]!
          sr += tr[r]! * c - ti[r]! * s
          si += tr[r]! * s + ti[r]! * c
        }
        re[o + q * m + k] = sr
        im[o + q * m + k] = si
      }
    }
  }
}

/** Slaney mel filters as sparse rows (first bin + weights), same construction as librosa / faster-whisper. */
function melFilters() {
  const melToHz = (m: number) => (m < 15 ? (200 / 3) * m : 1000 * Math.exp((Math.log(6.4) / 27) * (m - 15)))
  const maxMel = 45.245640471924965
  const f = Array.from({ length: N_MELS + 2 }, (_, i) => melToHz((maxMel * i) / (N_MELS + 1)))
  const rows: { start: number; w: Float64Array }[] = []
  for (let i = 0; i < N_MELS; i++) {
    const enorm = 2 / (f[i + 2]! - f[i]!)
    const w: number[] = []
    let start = -1
    for (let b = 0; b < N_BINS; b++) {
      const hz = (b * SR) / N_FFT
      const v = Math.max(0, Math.min((hz - f[i]!) / (f[i + 1]! - f[i]!), (f[i + 2]! - hz) / (f[i + 2]! - f[i + 1]!)))
      if (v > 0) { if (start < 0) start = b; w[b - start] = v * enorm }
      else if (start >= 0) break
    }
    rows.push({ start: Math.max(start, 0), w: Float64Array.from(w, (v) => v ?? 0) })
  }
  return rows
}

export class LogMel {
  private readonly fft = new Fft(N_FFT)
  private readonly filters = melFilters()
  private readonly hann = Float64Array.from({ length: N_FFT }, (_, n) => 0.5 - 0.5 * Math.cos((2 * Math.PI * n) / N_FFT))
  private readonly frame = new Float64Array(N_FFT)
  private readonly re = new Float64Array(N_FFT)
  private readonly im = new Float64Array(N_FFT)

  /** Frames produced for `samples` input samples. */
  static frames(samples: number) { return Math.floor(samples / HOP) }

  /** Returns [80 × T] row-major (mel-major), T = floor(len/160). `out` is reused when large enough. */
  compute(x: Float32Array, out?: Float32Array): Float32Array {
    return this.window(x, -1, out)
  }

  /**
   * Same result as compute(x), but for a window that starts at absolute stream sample `startSample` (multiple of 160):
   * frames whose 400-sample support lies inside the window are identical across overlapping windows, so they are
   * cached by absolute frame index. Only new frames and the reflect-padded edge frames are recomputed.
   */
  computeStream(x: Float32Array, startSample: number, out?: Float32Array): Float32Array {
    if (startSample % HOP) throw new Error('mel: startSample must be a multiple of 160')
    return this.window(x, startSample / HOP, out)
  }

  /** Forget cached frames (new stream, or different audio at the same sample indices). */
  reset() { this.tags.fill(-1) }

  private readonly cache = new Float32Array(CACHE_FRAMES * N_MELS)
  private readonly tags = new Int32Array(CACHE_FRAMES).fill(-1)

  private window(x: Float32Array, g0: number, out?: Float32Array): Float32Array {
    const L = x.length, T = LogMel.frames(L), pad = N_FFT / 2
    if (L <= pad) throw new Error('mel: input too short')
    const mel = out && out.length >= N_MELS * T ? out.subarray(0, N_MELS * T) : new Float32Array(N_MELS * T)
    // numpy 'reflect' padding: index -i -> i, L-1+i -> L-1-i
    const reflect = (i: number) => x[i < 0 ? -i : i >= L ? 2 * (L - 1) - i : i]!
    const plain = (i: number) => x[i]!
    for (let t = 0; t < T; t++) {
      const s0 = t * HOP - pad
      if (g0 < 0 || s0 < 0 || s0 + N_FFT > L) { this.frameLogMel(reflect, s0, mel, t, T); continue }
      const g = g0 + t, slot = g % CACHE_FRAMES
      if (this.tags[slot] !== g) { this.frameLogMel(plain, s0, this.cache, slot * N_MELS, 1); this.tags[slot] = g }
      for (let m = 0; m < N_MELS; m++) mel[m * T + t] = this.cache[slot * N_MELS + m]!
    }
    let max = -Infinity
    for (let i = 0; i < mel.length; i++) if (mel[i]! > max) max = mel[i]!
    const floor = max - 8
    for (let i = 0; i < mel.length; i++) mel[i] = (Math.max(mel[i]!, floor) + 4) / 4
    return mel
  }

  /** log10 mel energies of one frame starting at sample s0, written to dst[off + m·stride]. */
  private frameLogMel(at: (i: number) => number, s0: number, dst: Float32Array, off: number, stride: number) {
    for (let n = 0; n < N_FFT; n++) this.frame[n] = at(s0 + n) * this.hann[n]!
    this.fft.run(this.frame, this.re, this.im)
    for (let m = 0; m < N_MELS; m++) {
      const { start, w } = this.filters[m]!
      let acc = 0
      for (let j = 0; j < w.length; j++) {
        const b = start + j
        acc += w[j]! * (this.re[b]! * this.re[b]! + this.im[b]! * this.im[b]!)
      }
      dst[off + m * stride] = Math.log10(Math.max(acc, 1e-10))
    }
  }
}
