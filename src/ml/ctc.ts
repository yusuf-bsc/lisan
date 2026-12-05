/** Best-path CTC decode over per-frame argmax ids (0 = blank). */
export function greedy(ids: ArrayLike<number>, vocab: readonly string[]): string[] {
  const out: string[] = []
  let prev = 0
  for (let i = 0; i < ids.length; i++) {
    const id = ids[i]!
    if (id !== prev && id !== 0) out.push(vocab[id]!)
    prev = id
  }
  return out
}

export function argmaxRows(lp: Float32Array, rows: number, cols: number, out = new Int32Array(rows)) {
  for (let r = 0; r < rows; r++) {
    let best = 0, bv = -Infinity
    for (let c = 0; c < cols; c++) { const v = lp[r * cols + c]!; if (v > bv) { bv = v; best = c } }
    out[r] = best
  }
  return out
}

/** Levenshtein distance between symbol sequences. */
export function editDistance(a: readonly string[], b: readonly string[]): number {
  let prev = Array.from({ length: b.length + 1 }, (_, j) => j)
  for (let i = 1; i <= a.length; i++) {
    const cur = [i]
    for (let j = 1; j <= b.length; j++)
      cur[j] = Math.min(prev[j]! + 1, cur[j - 1]! + 1, prev[j - 1]! + (a[i - 1] === b[j - 1] ? 0 : 1))
    prev = cur
  }
  return prev[b.length]!
}
