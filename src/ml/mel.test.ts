import { readFileSync } from 'node:fs'
import { expect, test } from 'vitest'
import { LogMel, N_MELS } from './mel'

const f32 = (p: string) => { const b = readFileSync(new URL(p, import.meta.url)); return new Float32Array(b.buffer, b.byteOffset, b.byteLength / 4) }

test('log-mel matches faster-whisper FeatureExtractor(padding=0)', () => {
  const x = f32('./__fixtures__/mel-input.f32')
  const golden = f32('./__fixtures__/mel-golden.f32') // [80, T] row-major, from tools/prepare_bench.py
  const mel = new LogMel().compute(x)
  expect(mel.length).toBe(golden.length)
  expect(mel.length).toBe(N_MELS * LogMel.frames(x.length))
  let maxErr = 0
  for (let i = 0; i < mel.length; i++) maxErr = Math.max(maxErr, Math.abs(mel[i]! - golden[i]!))
  expect(maxErr).toBeLessThan(1e-4)
})

test('computeStream over sliding windows equals compute() per window', () => {
  const x = new Float32Array(16000 * 3).map((_, i) => Math.sin(i * 0.05) * 0.3 + Math.sin(i * 0.0071) * 0.2)
  const mel = new LogMel(), ref = new LogMel()
  const W = 20480
  for (let end = W; end <= x.length; end += 2560) {
    const win = x.subarray(end - W, end)
    const a = mel.computeStream(win, end - W), b = ref.compute(win)
    let maxErr = 0
    for (let i = 0; i < a.length; i++) maxErr = Math.max(maxErr, Math.abs(a[i]! - b[i]!))
    expect(maxErr).toBe(0)
  }
})
