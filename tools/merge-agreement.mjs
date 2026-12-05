// Merges agreement result files (ratios + counts) back into one, e.g. after a run resumed with ?from=.
//   node tools/merge-agreement.mjs out.json part1.json part2.json
import { readFileSync, writeFileSync } from 'node:fs'
const [out, ...parts] = process.argv.slice(2)
const files = parts.map((p) => JSON.parse(readFileSync(p, 'utf8')))
const sum = (f) => files.reduce((a, j) => a + f(j), 0)
const merged = {
  config: files[0].config, partial: files.some((j) => j.partial && j !== files.at(-1)), sources: parts,
  clips: sum((j) => j.clips), skipped: files.flatMap((j) => j.skipped), seconds: sum((j) => j.seconds),
  verify: (() => {
    const clips = sum((j) => j.verify.clips), exactMatch = sum((j) => j.verify.exactMatch)
    return { clips, exactMatch }
  })(),
  results: files[0].results.map((r0, wi) => {
    const rs = files.map((j) => j.results[wi])
    const refLen = rs.reduce((a, r) => a + r.refSymbols, 0)
    return {
      windowSec: r0.windowSec,
      buckets: r0.buckets.map((b0, bi) => {
        const bs = rs.map((r) => r.buckets[bi])
        const frames = bs.reduce((a, b) => a + b.frames, 0), nonBlank = bs.reduce((a, b) => a + b.nonBlank, 0)
        return {
          rcFromMs: b0.rcFromMs, rcToMs: b0.rcToMs, frames, nonBlank,
          agree: bs.reduce((a, b) => a + b.agree * b.frames, 0) / frames,
          nonBlankAgree: bs.reduce((a, b) => a + b.nonBlankAgree * b.nonBlank, 0) / nonBlank,
          meanProbOfFull: bs.reduce((a, b) => a + b.meanProbOfFull * b.frames, 0) / frames,
        }
      }),
      perImmediate: rs.reduce((a, r) => a + r.perImmediate * r.refSymbols, 0) / refLen,
      perSettled: rs.reduce((a, r) => a + r.perSettled * r.refSymbols, 0) / refLen,
      refSymbols: refLen,
    }
  }),
}
writeFileSync(out, JSON.stringify(merged, null, 1))
console.log('klip', merged.clips, 'verify', merged.verify.exactMatch + '/' + merged.verify.clips, 'dilewati', merged.skipped.join(' ') || '-')
for (const r of merged.results) {
  console.log(`W ${r.windowSec}s  PER langsung ${(100 * r.perImmediate).toFixed(1)}%  settled ${(100 * r.perSettled).toFixed(1)}%  (${r.refSymbols} simbol)`)
  console.log('   non-blank sama: ' + r.buckets.map((b) => `${b.rcFromMs}-${b.rcToMs ?? '∞'}: ${(100 * b.nonBlankAgree).toFixed(1)}%`).join(' | '))
}
