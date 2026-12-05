import { expect, test } from 'vitest'
import { Resampler } from './resample'

function run(inRate: number, freq: number, seconds = 1) {
  const r = new Resampler(inRate)
  const outAll: number[] = []
  const block = new Float32Array(128), out = new Float32Array(r.maxOut(128))
  for (let s = 0; s < inRate * seconds; s += 128) {
    for (let i = 0; i < 128; i++) block[i] = Math.sin((2 * Math.PI * freq * (s + i)) / inRate)
    const n = r.process(block, out)
    for (let i = 0; i < n; i++) outAll.push(out[i]!)
  }
  return outAll.slice(1600) // skip filter warm-up
}
const rms = (x: number[]) => Math.sqrt(x.reduce((a, v) => a + v * v, 0) / x.length)

for (const rate of [48000, 44100]) {
  test(`${rate} -> 16k keeps 1 kHz, rejects 12 kHz`, () => {
    const pass = run(rate, 1000)
    expect(pass.length).toBeGreaterThan(16000 - 1600 - 64)
    expect(rms(pass)).toBeCloseTo(Math.SQRT1_2, 2)
    // zero crossings of a 1 kHz tone in the output: 2 per ms
    let zc = 0
    for (let i = 1; i < pass.length; i++) if ((pass[i - 1]! < 0) !== (pass[i]! < 0)) zc++
    expect(zc / (pass.length / 16)).toBeCloseTo(2, 1)
    expect(rms(run(rate, 12000))).toBeLessThan(0.01) // > 37 dB alias rejection
  })
}
