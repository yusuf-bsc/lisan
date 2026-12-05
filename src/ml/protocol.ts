// Typed main <-> ML worker messages.
import type { Ring } from '../audio/ring'
import type { Backend, Precision } from './acoustic-model'

export interface Summary { n: number; p50: number; p95: number; max: number }

export type ToWorker =
  | { type: 'init'; backend: Backend; precision: Precision; threads: number }
  | { type: 'attach'; ring?: Ring; port?: MessagePort }
  | { type: 'clock'; epochMinusCtxMs: number }
  | { type: 'stream'; windowSec: number; stepSec: number; vadDb: number }
  | { type: 'stop' }
  | { type: 'bench'; windows: number[]; runs: number; verifyClips: number }
  | { type: 'agreement'; windows: number[]; from: number; to: number }

/** Raw sums per window size; ratios are taken in main.ts after summing over clip batches. */
export interface AgreementSums {
  sec: number
  /** right-context buckets of 80 ms; the last one is open-ended */
  b: { frames: number; agree: number; nonBlank: number; nonBlankAgree: number; prob: number }[]
  /** edits of the stream decoded with each frame committed at first sighting (right context < 160 ms) */
  immEdits: number
  /** edits with each frame committed once it has 320–480 ms of right context */
  setEdits: number
  refLen: number
}
export interface VerifySums { clips: number; exactMatch: number; edits: number; len: number }
export interface VerifyResult { clips: number; exactMatch: number; per: number }

export type FromWorker =
  | { type: 'ready'; model: string; backend: Backend; threads: number; isolated: boolean; loadMs: number; warmupMs: number }
  | { type: 'tick'; endSample: number; melMs: number; inferMs: number; latencyMs: number; dropped: number; skipped: boolean; settled: string }
  | { type: 'bench'; windows: { windowSec: number; mel: Summary; infer: Summary; total: Summary }[]; verify: VerifyResult }
  | { type: 'progress'; done: number; total: number }
  | { type: 'agreement'; sums: AgreementSums[]; verify: VerifySums; clips: number; skipped: string[]; seconds: number }
  | { type: 'error'; message: string }
