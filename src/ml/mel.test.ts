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
