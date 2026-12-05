// Serve ORT's wasm runtimes from our own origin (offline-capable, COEP-safe) instead of a CDN.
import { mkdirSync, copyFileSync } from 'node:fs'
const src = 'node_modules/onnxruntime-web/dist/'
mkdirSync('public/ort', { recursive: true })
for (const f of ['ort-wasm-simd-threaded.wasm', 'ort-wasm-simd-threaded.mjs', 'ort-wasm-simd-threaded.asyncify.wasm', 'ort-wasm-simd-threaded.asyncify.mjs'])
  copyFileSync(src + f, 'public/ort/' + f)
