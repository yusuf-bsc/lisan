// Single-producer / single-consumer ring of 16 kHz mono float32 samples.
// head[0] = total samples ever written. shortcut: int32 wraps after ~37 h of audio, fine for a session.
export const RATE = 16000
export const RING_SECONDS = 4

export interface Ring {
  data: Float32Array
  head: Int32Array
  /** ctx.currentTime (s) at which 16 kHz sample 0 entered the worklet; NaN until known */
  clock: Float64Array
}

export function createRing(shared: boolean): Ring {
  const B = shared ? SharedArrayBuffer : ArrayBuffer
  return {
    data: new Float32Array(new B(RATE * RING_SECONDS * 4)),
    head: new Int32Array(new B(4)),
    clock: new Float64Array(new B(8)).fill(NaN),
  }
}

export function ringWrite(r: Ring, x: Float32Array, n = x.length) {
  const cap = r.data.length
  const w = Atomics.load(r.head, 0)
  const at = w % cap
  const first = Math.min(n, cap - at)
  r.data.set(x.subarray(0, first), at)
  if (first < n) r.data.set(x.subarray(first, n), 0)
  Atomics.store(r.head, 0, w + n)
  Atomics.notify(r.head, 0) // no-op on a non-shared buffer (postMessage fallback)
}

/** Copies samples [end - out.length, end) into out. Caller keeps end within the last RING_SECONDS. */
export function ringRead(r: Ring, end: number, out: Float32Array) {
  const cap = r.data.length
  const start = end - out.length
  if (start < Atomics.load(r.head, 0) - cap) throw new Error('ring: requested samples already overwritten')
  const at = ((start % cap) + cap) % cap
  const first = Math.min(out.length, cap - at)
  out.set(r.data.subarray(at, at + first))
  if (first < out.length) out.set(r.data.subarray(0, out.length - first), first)
}
