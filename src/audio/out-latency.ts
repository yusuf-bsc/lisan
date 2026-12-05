// Correction playback path: pre-decoded AudioBuffer -> AudioBufferSourceNode on the already-running context.
import { summary } from '../stats'

export async function measureCorrectionPlayback(ctx: AudioContext, url: string, runs = 20) {
  const bytes = await (await fetch(url)).arrayBuffer()
  const t0 = performance.now()
  const buf = await ctx.decodeAudioData(bytes)
  const decodeMs = performance.now() - t0
  const callToOut: number[] = []
  for (let i = 0; i < runs; i++) {
    const src = new AudioBufferSourceNode(ctx, { buffer: buf })
    src.connect(ctx.destination)
    const callPerf = performance.now()
    const when = ctx.currentTime
    src.start(when)
    // Wait until the context clock has passed `when`, then map it to performance time at the speaker.
    await new Promise((r) => setTimeout(r, 60))
    const ts = ctx.getOutputTimestamp()
    if (ts.contextTime === undefined || ts.performanceTime === undefined) throw new Error('getOutputTimestamp unsupported')
    const outPerf = ts.performanceTime + (when - ts.contextTime) * 1000
    callToOut.push(outPerf - callPerf)
    await new Promise((r) => setTimeout(r, buf.duration * 1000 + 250))
  }
  return {
    sampleRate: ctx.sampleRate,
    baseLatencyMs: ctx.baseLatency * 1000,
    outputLatencyMs: ctx.outputLatency * 1000,
    decodeMs,
    wordDurationMs: buf.duration * 1000,
    /** play() call -> first sample at the output device, per getOutputTimestamp */
    playToOutputMs: summary(callToOut),
  }
}
