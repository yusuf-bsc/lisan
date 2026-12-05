// M0 spike page: mic/file -> AudioWorklet -> SAB ring -> ML worker -> CTC log-probs, plus the measurements.
// Debug-only UI; the product UI from design/ comes in M2.
import '../design/tokens.css'
import './spike.css'
import workletUrl from './audio/capture-worklet.ts?worker&url'
import { createRing } from './audio/ring'
import { measureCorrectionPlayback } from './audio/out-latency'
import type { Backend, Precision } from './ml/acoustic-model'
import type { AgreementSums, FromWorker, ToWorker } from './ml/protocol'
import { Rolling, summary } from './stats'

const q = new URLSearchParams(location.search)
const device = (q.get('device') ?? 'unknown').replace(/[^\w-]/g, '')
const $ = <T extends HTMLElement>(id: string) => document.getElementById(id) as T
const log = (s: string) => { $('log').textContent += s + '\n'; console.log(s) }
const epochNow = () => performance.timeOrigin + performance.now()

async function save(name: string, data: unknown) {
  const body = JSON.stringify({ device, userAgent: navigator.userAgent, cores: navigator.hardwareConcurrency, isolated: crossOriginIsolated, at: new Date().toISOString(), ...(data as object) }, null, 1)
  const r = await fetch(`/__results?name=${device}-${name}`, { method: 'POST', body }).catch(() => undefined)
  log(r?.ok ? `tersimpan: .cache/results/${device}-${name}.json` : `gagal simpan ${name} (hanya di dev server)`)
}

interface Config { backend: Backend; precision: Precision; threads: number }
const defaultThreads = Math.min(4, navigator.hardwareConcurrency || 2)
const parseConfig = (s: string): Config => {
  const [backend, precision, t] = s.split('-') as [Backend, Precision, string?]
  return { backend, precision, threads: Number(t ?? defaultThreads) }
}
const label = (c: Config) => `${c.backend}-${c.precision}-t${c.threads}`

function spawn(cfg: Config) {
  const w = new Worker(new URL('./ml/worker.ts', import.meta.url), { type: 'module' })
  const send = (m: ToWorker, transfer: Transferable[] = []) => w.postMessage(m, transfer)
  const next = <T extends FromWorker['type']>(type: T) =>
    new Promise<Extract<FromWorker, { type: T }>>((res, rej) => {
      const h = (e: MessageEvent<FromWorker>) => {
        if (e.data.type === 'error') { w.removeEventListener('message', h); rej(new Error(e.data.message)) }
        else if (e.data.type === 'progress') $('progress').textContent = `${e.data.done}/${e.data.total}`
        else if (e.data.type === type) { w.removeEventListener('message', h); res(e.data as Extract<FromWorker, { type: T }>) }
      }
      w.addEventListener('message', h)
      // A worker that dies (wasm OOM / abort) never posts; surface it instead of waiting forever.
      w.addEventListener('error', (e) => rej(new Error('worker crashed: ' + e.message)), { once: true })
    })
  const ready = next('ready')
  send({ type: 'init', ...cfg })
  return { w, send, next, ready }
}

// ---------- audio graph (one AudioContext for capture and correction playback) ----------
let ctx: AudioContext | undefined
async function audio() {
  if (!ctx) {
    ctx = new AudioContext({ latencyHint: 'interactive' })
    await ctx.audioWorklet.addModule(workletUrl)
  }
  await ctx.resume()
  return ctx
}

async function fileSource(c: AudioContext, seconds = 90) {
  const man = (await (await fetch('/bench-audio/manifest.json')).json()) as { clips: { id: string; samples: number }[] }
  const parts: Float32Array<ArrayBuffer>[] = []
  let n = 0
  for (const clip of man.clips) {
    if (n > seconds * 16000) break
    const x = new Float32Array(await (await fetch(`/bench-audio/${clip.id}.f32`)).arrayBuffer())
    parts.push(x, new Float32Array(8000)) // 0.5 s gap between ayat
    n += x.length + 8000
  }
  const buf = new AudioBuffer({ length: n, sampleRate: 16000, numberOfChannels: 1 })
  parts.reduce((o, p) => (buf.copyToChannel(p, 0, o), o + p.length), 0)
  const src = new AudioBufferSourceNode(c, { buffer: buf, loop: true })
  src.start()
  return src
}

interface Live { stop(): void; stats: () => LiveStats }
interface LiveStats { infer: number[]; mel: number[]; latency: number[]; dropped: number; skipped: number; ticks: number }

async function startLive(cfg: Config, source: 'mic' | 'file', windowSec: number, onTick?: (m: Extract<FromWorker, { type: 'tick' }>) => void): Promise<Live> {
  const c = await audio()
  // Same SABs go to the worklet (writer) and the worker (reader). No SAB -> MessagePort fallback.
  const ring = crossOriginIsolated ? createRing(true) : undefined
  const node = new AudioWorkletNode(c, 'capture', {
    numberOfInputs: 1, numberOfOutputs: 1, channelCount: 1, channelCountMode: 'explicit',
    processorOptions: { ring },
  })
  const wk = spawn(cfg)
  const r = await wk.ready
  log(`siap: ${r.model} ${r.backend} t${r.threads} isolated=${r.isolated} load ${r.loadMs.toFixed(0)} ms, warmup ${r.warmupMs.toFixed(0)} ms`)
  if (ring) {
    wk.send({ type: 'attach', ring })
  } else {
    const ch = new MessageChannel()
    node.port.postMessage(ch.port1, [ch.port1])
    wk.send({ type: 'attach', port: ch.port2 }, [ch.port2])
  }

  // ctx.currentTime -> epoch ms. Min over recent reads = reads right after a render quantum (least stale).
  let best = Infinity, n = 0
  const clock = setInterval(() => {
    best = Math.min(best, epochNow() - c.currentTime * 1000)
    if (++n % 10 === 0) { wk.send({ type: 'clock', epochMinusCtxMs: best }); best = Infinity }
  }, 100)
  wk.send({ type: 'clock', epochMinusCtxMs: epochNow() - c.currentTime * 1000 })

  let src: AudioNode
  let stream: MediaStream | undefined
  if (source === 'mic') {
    stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true, channelCount: 1 } })
    src = c.createMediaStreamSource(stream)
  } else {
    src = await fileSource(c)
  }
  const sink = new GainNode(c, { gain: 0 }) // keeps the worklet pulled without making it audible
  src.connect(node).connect(sink).connect(c.destination)
  if (source === 'file') src.connect(c.destination) // hear the test recitation

  const st: LiveStats = { infer: [], mel: [], latency: [], dropped: 0, skipped: 0, ticks: 0 }
  wk.w.addEventListener('message', (e: MessageEvent<FromWorker>) => {
    const m = e.data
    if (m.type === 'error') log('ERROR ' + m.message)
    if (m.type !== 'tick') return
    st.ticks++
    st.dropped += m.dropped
    if (m.skipped) st.skipped++
    else { st.infer.push(m.inferMs); st.mel.push(m.melMs); st.latency.push(m.latencyMs) }
    onTick?.(m)
  })
  wk.send({ type: 'stream', windowSec, stepSec: 0.16, vadDb: Number(q.get('vad') ?? -60) })
  overlayState.model = `${r.model} ${r.backend} t${r.threads}`
  return {
    stats: () => st,
    stop() {
      clearInterval(clock)
      wk.send({ type: 'stop' })
      wk.w.terminate()
      src.disconnect(); node.disconnect(); sink.disconnect()
      if (src instanceof AudioBufferSourceNode) src.stop()
      stream?.getTracks().forEach((t) => t.stop())
    },
  }
}

// ---------- debug overlay (?debug=1) ----------
const overlayState = { model: '-', infer: new Rolling(), mel: new Rolling(), latency: new Rolling(), dropped: 0, skipped: 0, heard: '', fps: 0 }
function onTick(m: Extract<FromWorker, { type: 'tick' }>) {
  const o = overlayState
  o.dropped += m.dropped
  if (m.skipped) { o.skipped++; return }
  o.infer.push(m.inferMs); o.mel.push(m.melMs); o.latency.push(m.latencyMs)
  o.heard = (o.heard + m.settled).slice(-80)
}
if (q.get('debug') === '1') {
  const el = $('overlay')
  el.hidden = false
  let frames = 0, last = performance.now()
  const f = (v: number) => (Number.isFinite(v) ? v.toFixed(1) : '-')
  const loop = () => {
    frames++
    const now = performance.now()
    if (now - last >= 500) {
      const o = overlayState
      o.fps = (frames * 1000) / (now - last); frames = 0; last = now
      const heap = (performance as Performance & { memory?: { usedJSHeapSize: number } }).memory?.usedJSHeapSize
      el.textContent = [
        `model    ${o.model}  isolated=${crossOriginIsolated}`,
        `infer    p50 ${f(o.infer.p50)}  p95 ${f(o.infer.p95)} ms`,
        `mel      p50 ${f(o.mel.p50)}  p95 ${f(o.mel.p95)} ms`,
        `audio→lp p50 ${f(o.latency.p50)}  p95 ${f(o.latency.p95)} ms`,
        `drop ${o.dropped}  vad-skip ${o.skipped}  fps ${f(o.fps)}`,
        `out base ${f((ctx?.baseLatency ?? NaN) * 1000)}  output ${f((ctx?.outputLatency ?? NaN) * 1000)} ms`,
        `heap(main) ${heap ? (heap / 2 ** 20).toFixed(1) + ' MB' : '-'}`,
      ].join('\n') + `\n` + o.heard
    }
    requestAnimationFrame(loop)
  }
  requestAnimationFrame(loop)
}

// ---------- actions ----------
const cfgSel = () => parseConfig($<HTMLSelectElement>('config').value)
const winSel = () => Number($<HTMLSelectElement>('window').value)
let live: Live | undefined

async function runBench() {
  const configs = (q.get('configs') ?? `wasm-int8-1,wasm-int8-2,wasm-int8-4,webgpu-fp16`).split(',').map(parseConfig)
  const out: unknown[] = []
  for (const cfg of configs) {
    log(`bench ${label(cfg)} …`)
    const wk = spawn(cfg)
    try {
      const ready = await wk.ready
      const res = wk.next('bench')
      wk.send({ type: 'bench', windows: [1.0, 1.28, 1.6], runs: Number(q.get('runs') ?? 100), verifyClips: 30 })
      const b = await res
      out.push({ config: label(cfg), ready, ...b })
      for (const w of b.windows) log(`  ${w.windowSec}s  total p50 ${w.total.p50.toFixed(1)} p95 ${w.total.p95.toFixed(1)}  (mel p50 ${w.mel.p50.toFixed(1)}, infer p50 ${w.infer.p50.toFixed(1)})`)
      log(`  cocok dgn Python: ${b.verify.exactMatch}/${b.verify.clips}, PER ${(b.verify.per * 100).toFixed(2)}%`)
    } catch (e) {
      out.push({ config: label(cfg), error: String(e) })
      log(`  GAGAL: ${String(e).split('\n')[0]}`)
    }
    wk.w.terminate()
  }
  await save('bench', { webgpu: 'gpu' in navigator, configs: out })
}

async function runAgreement() {
  const cfg = parseConfig(q.get('agreeConfig') ?? 'wasm-int8')
  const windows = [1.0, 1.28, 1.6]
  const total = Number(q.get('clips') ?? 276), batch = 23
  let sums: AgreementSums[] | undefined
  const verify = { clips: 0, exactMatch: 0, edits: 0, len: 0 }
  const skipped: string[] = []
  let clips = 0, seconds = 0
  log(`kesesuaian (${label(cfg)}), ${total} klip, ${batch} klip per worker`)
  // Fresh worker per batch: bounded memory, and a crash loses one batch, not the run.
  for (let from = Number(q.get('from') ?? 0); from < total; from += batch) {
    const wk = spawn(cfg)
    await wk.ready
    const res = wk.next('agreement')
    wk.send({ type: 'agreement', windows, from, to: Math.min(total, from + batch) })
    const r = await res
    wk.w.terminate()
    sums = sums ? sums.map((a, i) => addSums(a, r.sums[i]!)) : r.sums
    for (const k of ['clips', 'exactMatch', 'edits', 'len'] as const) verify[k] += r.verify[k]
    skipped.push(...r.skipped); clips += r.clips; seconds += r.seconds
    log(`  klip ${Math.min(total, from + batch)}/${total} (${Math.round(seconds)} s)`)
    await save(`agreement-${label(cfg)}`, agreementReport(label(cfg), sums, verify, clips, skipped, seconds, from + batch < total))
  }
  for (const a of agreementReport(label(cfg), sums!, verify, clips, skipped, seconds, false).results) {
    const edge = a.buckets[0]!, settled = a.buckets[4]!
    log(`  ${a.windowSec}s  tepi 0–80ms: ${(edge.nonBlankAgree * 100).toFixed(1)}% non-blank sama | 320–400ms: ${(settled.nonBlankAgree * 100).toFixed(1)}% | PER langsung ${(a.perImmediate * 100).toFixed(2)}%, settled ${(a.perSettled * 100).toFixed(2)}%`)
  }
  log('selesai kesesuaian')
}

function addSums(a: AgreementSums, b: AgreementSums): AgreementSums {
  return {
    sec: a.sec,
    b: a.b.map((x, i) => { const y = b.b[i]!; return { frames: x.frames + y.frames, agree: x.agree + y.agree, nonBlank: x.nonBlank + y.nonBlank, nonBlankAgree: x.nonBlankAgree + y.nonBlankAgree, prob: x.prob + y.prob } }),
    immEdits: a.immEdits + b.immEdits, setEdits: a.setEdits + b.setEdits, refLen: a.refLen + b.refLen,
  }
}

function agreementReport(config: string, sums: AgreementSums[], v: { clips: number; exactMatch: number; edits: number; len: number }, clips: number, skipped: string[], seconds: number, partial: boolean) {
  return {
    config, partial, clips, skipped, seconds,
    verify: { clips: v.clips, exactMatch: v.exactMatch, per: v.edits / v.len },
    results: sums.map((a) => ({
      windowSec: a.sec,
      buckets: a.b.map((s, i) => ({
        rcFromMs: i * 80, rcToMs: i === a.b.length - 1 ? null : (i + 1) * 80,
        frames: s.frames, agree: s.agree / s.frames, nonBlank: s.nonBlank, nonBlankAgree: s.nonBlankAgree / s.nonBlank, meanProbOfFull: s.prob / s.frames,
      })),
      perImmediate: a.immEdits / a.refLen, perSettled: a.setEdits / a.refLen, refSymbols: a.refLen,
    })),
  }
}

async function runSoak() {
  const minutes = Number(q.get('minutes') ?? 10)
  const cfg = cfgSel()
  const lock = await navigator.wakeLock?.request('screen').catch(() => undefined)
  live?.stop()
  const l = (live = await startLive(cfg, 'file', winSel(), onTick))
  const samples: unknown[] = []
  const mem: { tSec: number; bytes: number; source: string }[] = []
  const t0 = performance.now()
  type M = { measureUserAgentSpecificMemory?: () => Promise<{ bytes: number }> }
  const measure = (performance as Performance & M).measureUserAgentSpecificMemory?.bind(performance)
  let prevTicks = 0
  log(`soak ${minutes} menit: ${label(cfg)}, jendela ${winSel()} s`)
  for (let i = 1; i <= minutes * 6; i++) {
    await new Promise((r) => setTimeout(r, 10_000))
    const tSec = (performance.now() - t0) / 1000
    const st = l.stats()
    const recent = st.infer.slice(prevTicks)
    prevTicks = st.infer.length
    const heap = (performance as Performance & { memory?: { usedJSHeapSize: number } }).memory?.usedJSHeapSize
    if (measure) measure().then((m) => mem.push({ tSec, bytes: m.bytes, source: 'measureUserAgentSpecificMemory' })).catch(() => undefined)
    else if (heap) mem.push({ tSec, bytes: heap, source: 'performance.memory (main thread only)' })
    samples.push({ tSec, ticks: st.ticks, dropped: st.dropped, infer: summary(recent) })
    $('progress').textContent = `soak ${Math.round(tSec)} s`
  }
  const st = l.stats()
  l.stop()
  await new Promise((r) => setTimeout(r, 20_000)) // let the last memory measurements resolve
  await lock?.release()
  await save(`soak-${label(cfg)}-w${winSel()}`, {
    config: label(cfg), windowSec: winSel(), minutes,
    infer: summary(st.infer), mel: summary(st.mel), latency: summary(st.latency),
    ticks: st.ticks, dropped: st.dropped, skipped: st.skipped, samples, memory: mem,
  })
}

async function runAudioOut() {
  const c = await audio()
  const route = $<HTMLSelectElement>('route').value
  log(`suara koreksi via ${route} …`)
  const r = await measureCorrectionPlayback(c, '/bench-audio/wbw/078_001_001.mp3', 20)
  log(`  base ${r.baseLatencyMs.toFixed(1)} ms, output ${r.outputLatencyMs.toFixed(1)} ms, play→keluar p50 ${r.playToOutputMs.p50.toFixed(1)} p95 ${r.playToOutputMs.p95.toFixed(1)} ms`)
  await save(`audio-out-${route}`, { route, ...r })
}

const guard = (fn: () => Promise<void>) => () => { fn().catch((e: unknown) => log('ERROR ' + String(e))) }
$('mic').onclick = guard(async () => { live?.stop(); live = await startLive(cfgSel(), 'mic', winSel(), onTick) })
$('file').onclick = guard(async () => { live?.stop(); live = await startLive(cfgSel(), 'file', winSel(), onTick) })
$('stop').onclick = () => { live?.stop(); live = undefined }
$('bench').onclick = guard(runBench)
$('agree').onclick = guard(runAgreement)
$('soak').onclick = guard(runSoak)
$('audioOut').onclick = guard(runAudioOut)
$<HTMLSelectElement>('config').value = q.get('config') ?? `wasm-int8-${defaultThreads}`
if (q.get('window')) $<HTMLSelectElement>('window').value = q.get('window')!
log(`crossOriginIsolated=${crossOriginIsolated}  cores=${navigator.hardwareConcurrency}  webgpu=${'gpu' in navigator}  device=${device}`)
if (q.get('auto') === 'bench') guard(runBench)()
if (q.get('auto') === 'agreement') guard(runAgreement)()
