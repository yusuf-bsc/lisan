// ML worker: reads 16 kHz audio from the ring, runs the acoustic model on a fixed sliding window every step.
// Nothing here touches the DOM; the main thread only receives numbers and decoded symbols.
import { createRing, ringRead, ringWrite, RATE, type Ring } from '../audio/ring'
import { TajweedV2, type AcousticModel } from './acoustic-model'
import { argmaxRows, editDistance, greedy } from './ctc'
import type { AgreementResult, BucketStat, FromWorker, ToWorker, VerifyResult } from './protocol'
import { summary } from '../stats'

const post = (m: FromWorker) => postMessage(m)
const epochNow = () => performance.timeOrigin + performance.now()

let model: AcousticModel | undefined
let ring: Ring | undefined
let wake: (() => void) | undefined
let epochMinusCtxMs = NaN
let running = false

onmessage = (e: MessageEvent<ToWorker>) => {
  handle(e.data).catch((err: unknown) => post({ type: 'error', message: String((err as Error)?.stack ?? err) }))
}

async function handle(m: ToWorker) {
  switch (m.type) {
    case 'init': {
      const t0 = performance.now()
      model = await TajweedV2.create(m)
      const t1 = performance.now()
      const warm = new Float32Array(RATE * 1.28).map(() => (Math.random() - 0.5) * 0.01)
      for (let i = 0; i < 3; i++) await model.infer(warm, warm.length)
      post({ type: 'ready', model: model.name, backend: model.backend, threads: m.threads, isolated: crossOriginIsolated, loadMs: t1 - t0, warmupMs: performance.now() - t1 })
      break
    }
    case 'attach':
      if (m.ring) ring = m.ring
      else if (m.port) {
        const r = (ring = createRing(false))
        m.port.onmessage = (e: MessageEvent<{ type: 'clock'; t0: number } | { type: 'pcm'; pcm: Float32Array }>) => {
          if (e.data.type === 'clock') r.clock[0] = e.data.t0
          else ringWrite(r, e.data.pcm)
          wake?.()
        }
      }
      break
    case 'clock': epochMinusCtxMs = m.epochMinusCtxMs; break
    case 'stream': void stream(m.windowSec, m.stepSec, m.vadDb); break
    case 'stop': running = false; wake?.(); break
    case 'bench': post({ type: 'bench', ...(await bench(m.windows, m.runs, m.verifyClips)) }); break
    case 'agreement': post({ type: 'agreement', ...(await agreement(m.windows, m.maxClips)) }); break
  }
}

async function waitForData(r: Ring, seen: number) {
  if (r.head.buffer instanceof SharedArrayBuffer && Atomics.waitAsync) {
    const w = Atomics.waitAsync(r.head, 0, seen, 200)
    if (w.async) await w.value
  } else {
    await new Promise<void>((res) => { wake = res; setTimeout(res, 50) })
  }
}

async function stream(windowSec: number, stepSec: number, vadDb: number) {
  if (!model || !ring) throw new Error('stream: init + attach first')
  const r = ring, mdl = model
  const W = Math.round(windowSec * RATE), S = Math.round(stepSec * RATE)
  const win = new Float32Array(W)
  const V = mdl.vocab.length
  mdl.reset()
  let next = Math.max(W, Math.ceil(Atomics.load(r.head, 0) / S) * S)
  let lastSettled = -1, prevId = 0
  running = true
  while (running) {
    const total = Atomics.load(r.head, 0)
    if (total < next) { await waitForData(r, total); continue }
    let dropped = 0
    if (total - next >= S) { dropped = Math.floor((total - next) / S); next += dropped * S } // behind: jump to newest step
    ringRead(r, next, win)
    let e = 0
    for (let i = W - S; i < W; i++) e += win[i]! * win[i]!
    const db = 10 * Math.log10(e / S + 1e-12)
    const audioEpoch = (r.clock[0]! + next / RATE) * 1000 + epochMinusCtxMs
    if (db < vadDb) {
      post({ type: 'tick', endSample: next, melMs: 0, inferMs: 0, latencyMs: epochNow() - audioEpoch, dropped, skipped: true, settled: '' })
      next += S
      continue
    }
    const b = await mdl.infer(win, next)
    // frames with 320–480 ms of right context are "settled"; emit each once, carrying CTC collapse state
    const ids = argmaxRows(b.logprobs, b.frames, V)
    let settled = ''
    for (let j = b.frames - 24; j <= b.frames - 17; j++) {
      const abs = b.firstFrame + j
      if (j < 0 || abs <= lastSettled) continue
      lastSettled = abs
      const id = ids[j]!
      if (id !== prevId && id !== 0) settled += mdl.vocab[id]
      prevId = id
    }
    post({ type: 'tick', endSample: next, melMs: b.melMs, inferMs: b.inferMs, latencyMs: epochNow() - audioEpoch, dropped, skipped: false, settled })
    next += S
  }
}

interface Clip { id: string; samples: number; refHeard: string }
interface Manifest { lead: number; clips: Clip[] }
const manifest = async () => (await (await fetch('/bench-audio/manifest.json')).json()) as Manifest
const loadClip = async (id: string) => new Float32Array(await (await fetch(`/bench-audio/${id}.f32`)).arrayBuffer())

async function decodeFull(mdl: AcousticModel, x: Float32Array) {
  const b = await mdl.infer(x, x.length)
  return { b, ids: argmaxRows(b.logprobs, b.frames, mdl.vocab.length) }
}

/** Full-context decode exactly like Hisnlabs inference.py, compared with the Python reference. */
async function verify(mdl: AcousticModel, man: Manifest, n: number): Promise<VerifyResult> {
  let exact = 0, edits = 0, len = 0
  const clips = man.clips.slice(0, n)
  for (const c of clips) {
    const x = await loadClip(c.id)
    mdl.reset()
    const padded = new Float32Array(x.length + 2 * man.lead)
    padded.set(x, man.lead)
    const heard = greedy((await decodeFull(mdl, padded)).ids, mdl.vocab)
    const ref = [...c.refHeard]
    if (heard.join('') === c.refHeard) exact++
    edits += editDistance(heard, ref)
    len += ref.length
  }
  return { clips: clips.length, exactMatch: exact, per: edits / len }
}

async function bench(windows: number[], runs: number, verifyClips: number) {
  const mdl = model!
  const man = await manifest()
  const parts: Float32Array[] = []
  for (let i = 0, n = 0; n < RATE * 12; i++) { const x = await loadClip(man.clips[i]!.id); parts.push(x); n += x.length }
  const audio = new Float32Array(parts.reduce((a, p) => a + p.length, 0))
  parts.reduce((o, p) => (audio.set(p, o), o + p.length), 0)
  const out = []
  mdl.reset()
  for (const sec of windows) {
    const W = Math.round(sec * RATE)
    for (let i = 0; i < 5; i++) await mdl.infer(audio.subarray(0, W), W)
    const mel: number[] = [], inf: number[] = [], tot: number[] = []
    for (let i = 0; i < runs; i++) {
      const off = (i * 2560) % (audio.length - W)
      const b = await mdl.infer(audio.subarray(off, off + W), off + W)
      mel.push(b.melMs); inf.push(b.inferMs); tot.push(b.melMs + b.inferMs)
    }
    out.push({ windowSec: sec, mel: summary(mel), infer: summary(inf), total: summary(tot) })
    post({ type: 'progress', done: out.length, total: windows.length })
  }
  return { windows: out, verify: await verify(mdl, man, verifyClips) }
}

/**
 * Sliding window vs full context on the same stream. Each clip is embedded as
 * [1.6 s silence | clip | 0.64 s silence] so every clip frame is seen by full windows at every right-context offset.
 */
async function agreement(windows: number[], maxClips: number) {
  const mdl = model!
  const V = mdl.vocab.length
  const man = await manifest()
  const clips = man.clips.slice(0, maxClips)
  const PRE = 25600, POST = 10240, STEP = 2560, FRAME = 320, NB = 9
  const t0 = performance.now()
  const acc = windows.map((sec) => ({
    sec,
    b: Array.from({ length: NB }, () => ({ frames: 0, agree: 0, nonBlank: 0, nonBlankAgree: 0, prob: 0 })),
    immEdits: 0, setEdits: 0, refLen: 0,
  }))
  const skipped: string[] = []
  for (const [ci, c] of clips.entries()) {
    const x = await loadClip(c.id)
    const stream = new Float32Array(PRE + x.length + POST)
    stream.set(x, PRE)
    if (stream.length > 30 * RATE) { skipped.push(c.id); continue } // model limit: 3000 mel frames
    mdl.reset()
    const full = await decodeFull(mdl, stream)
    const f0 = PRE / FRAME, f1 = Math.floor((PRE + x.length) / FRAME)
    const ref = greedy(full.ids.subarray(f0, f1), mdl.vocab)
    for (const a of acc) {
      const W = Math.round(a.sec * RATE)
      const imm = new Int32Array(f1 - f0).fill(-1), set = new Int32Array(f1 - f0).fill(-1)
      for (let E = W; E <= stream.length; E += STEP) {
        const b = await mdl.infer(stream.subarray(E - W, E), E)
        const ids = argmaxRows(b.logprobs, b.frames, V)
        for (let j = 0; j < b.frames; j++) {
          const abs = b.firstFrame + j
          if (abs < f0 || abs >= f1) continue
          const rc = (b.frames - 1 - j) * 20
          const s = a.b[Math.min(NB - 1, Math.floor(rc / 80))]!
          const want = full.ids[abs]!, got = ids[j]!
          s.frames++
          if (got === want) s.agree++
          if (want !== 0) { s.nonBlank++; if (got === want) s.nonBlankAgree++ }
          s.prob += Math.exp(b.logprobs[j * V + want]!)
          if (rc < 160 && imm[abs - f0] === -1) imm[abs - f0] = got
          if (rc >= 320 && rc < 480) set[abs - f0] = got
        }
      }
      a.immEdits += editDistance(greedy(imm.map((v) => Math.max(v, 0)), mdl.vocab), ref)
      a.setEdits += editDistance(greedy(set.map((v) => Math.max(v, 0)), mdl.vocab), ref)
      a.refLen += ref.length
    }
    post({ type: 'progress', done: ci + 1, total: clips.length })
  }
  const results: AgreementResult[] = acc.map((a) => ({
    windowSec: a.sec,
    buckets: a.b.map((s, i): BucketStat => ({
      rcFromMs: i * 80, rcToMs: i === NB - 1 ? Infinity : (i + 1) * 80,
      frames: s.frames, agree: s.agree / s.frames, nonBlank: s.nonBlank, nonBlankAgree: s.nonBlankAgree / s.nonBlank, meanProbOfFull: s.prob / s.frames,
    })),
    perImmediate: a.immEdits / a.refLen, perSettled: a.setEdits / a.refLen, refSymbols: a.refLen,
  }))
  return { results, verify: await verify(mdl, man, man.clips.length), clips: clips.length - skipped.length, skipped, seconds: (performance.now() - t0) / 1000 }
}
