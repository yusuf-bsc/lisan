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
  | { type: 'agreement'; windows: number[]; maxClips: number }

export interface BucketStat { rcFromMs: number; rcToMs: number; frames: number; agree: number; nonBlank: number; nonBlankAgree: number; meanProbOfFull: number }
export interface AgreementResult {
  windowSec: number
  buckets: BucketStat[]
  /** phoneme error rate of the decoded stream vs full-context decode, committing each frame at its first sighting */
  perImmediate: number
  /** same, committing each frame once it has 320–480 ms of right context */
  perSettled: number
  refSymbols: number
}
export interface VerifyResult { clips: number; exactMatch: number; per: number }

export type FromWorker =
  | { type: 'ready'; model: string; backend: Backend; threads: number; isolated: boolean; loadMs: number; warmupMs: number }
  | { type: 'tick'; endSample: number; melMs: number; inferMs: number; latencyMs: number; dropped: number; skipped: boolean; settled: string }
  | { type: 'bench'; windows: { windowSec: number; mel: Summary; infer: Summary; total: Summary }[]; verify: VerifyResult }
  | { type: 'progress'; done: number; total: number }
  | { type: 'agreement'; results: AgreementResult[]; verify: VerifyResult; clips: number; skipped: string[]; seconds: number }
  | { type: 'error'; message: string }
