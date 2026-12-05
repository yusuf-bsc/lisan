// Swappable acoustic model. The aligner and UI only see frames of CTC log-probs with absolute frame indices,
// so a sliding-window model (now) and a cache-aware streaming model (plan D) look the same to them.
import type * as Ort from 'onnxruntime-web'
import { LogMel, N_MELS } from './mel'

export type Backend = 'wasm' | 'webgpu'
export type Precision = 'int8' | 'fp16' | 'fp32'

export interface FrameBatch {
  /** absolute index of the first frame (frame = frameMs of audio from stream sample 0) */
  firstFrame: number
  frames: number
  /** [frames × vocab.length] row-major natural-log probabilities; column 0 = CTC blank */
  logprobs: Float32Array
  melMs: number
  inferMs: number
}

export interface AcousticModel {
  readonly name: string
  readonly backend: Backend
  readonly frameMs: number
  readonly vocab: readonly string[]
  /**
   * Scores the audio window that ends at absolute 16 kHz sample `endSample`.
   * Frames may repeat ones from earlier calls; the later estimate has more right context and wins.
   */
  infer(window: Float32Array, endSample: number): Promise<FrameBatch>
  /** Drop streaming state (caches): call when the audio at a given sample index is no longer the same stream. */
  reset(): void
  dispose(): Promise<void>
}

/** Hisnlabs/tajweed-v2: Whisper-base encoder + CTC over the Quran phonetic script, 20 ms frames. */
export class TajweedV2 implements AcousticModel {
  readonly name: string
  readonly frameMs = 20
  private readonly mel = new LogMel()
  private melBuf = new Float32Array(0)
  private readonly riwaya: Ort.Tensor

  private constructor(
    private readonly ort: typeof Ort,
    private readonly session: Ort.InferenceSession,
    readonly backend: Backend,
    readonly vocab: readonly string[],
    precision: Precision,
  ) {
    this.name = `tajweed-v2-${precision}`
    this.riwaya = new ort.Tensor('int64', BigInt64Array.from([0n]), [1]) // 0 = Hafs
  }

  static async create(opts: { backend: Backend; precision: Precision; threads: number; base?: string }): Promise<TajweedV2> {
    const base = opts.base ?? '/models/tajweed-v2/'
    // The WebGPU bundle ships a 2x larger wasm; the wasm path loads only the plain SIMD+threads runtime.
    const ort = opts.backend === 'webgpu' ? await import('onnxruntime-web/webgpu') : await import('onnxruntime-web/wasm')
    ort.env.wasm.numThreads = opts.threads
    const cfg = (await (await fetch(base + 'config.json')).json()) as { phonemes: string[] }
    const session = await ort.InferenceSession.create(`${base}model-${opts.precision}.onnx`, {
      executionProviders: [opts.backend],
      graphOptimizationLevel: 'all',
    })
    return new TajweedV2(ort, session, opts.backend, ['∅', ...cfg.phonemes], opts.precision)
  }

  async infer(window: Float32Array, endSample: number): Promise<FrameBatch> {
    const t0 = performance.now()
    // even number of mel frames, at most 3000 (30 s), truncated after normalisation like Hisnlabs inference.py
    const T = Math.min(3000, LogMel.frames(window.length) & ~1)
    const startSample = endSample - window.length
    if (this.melBuf.length < N_MELS * LogMel.frames(window.length)) this.melBuf = new Float32Array(N_MELS * LogMel.frames(window.length))
    const full = startSample >= 0 && startSample % 160 === 0 ? this.mel.computeStream(window, startSample, this.melBuf) : this.mel.compute(window, this.melBuf)
    const Tfull = LogMel.frames(window.length)
    const mel = T === Tfull ? full : packFrames(full, Tfull, T)
    const t1 = performance.now()
    const input = new this.ort.Tensor('float32', mel, [1, N_MELS, T])
    const out = await this.session.run({ mel: input, riwaya: this.riwaya })
    const lp = out.logprobs!
    const logprobs = (await lp.getData()) as Float32Array
    const frames = lp.dims[1]!
    input.dispose()
    lp.dispose()
    const t2 = performance.now()
    // output frame i covers mel frames 2i, 2i+1 = samples [start + 320 i, start + 320 (i+1))
    return { firstFrame: Math.round(startSample / 320), frames, logprobs, melMs: t1 - t0, inferMs: t2 - t1 }
  }

  reset() { this.mel.reset() }

  async dispose() { await this.session.release() }
}

function packFrames(mel: Float32Array, from: number, to: number) {
  const out = new Float32Array(N_MELS * to)
  for (let m = 0; m < N_MELS; m++) out.set(mel.subarray(m * from, m * from + to), m * to)
  return out
}
