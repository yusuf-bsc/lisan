// Downloads Hisnlabs/tajweed-v2 (Apache-2.0) ONNX files into public/models/ (gitignored).
import { mkdirSync, existsSync, writeFileSync } from 'node:fs'
const base = 'https://huggingface.co/Hisnlabs/tajweed-v2/resolve/main/'
mkdirSync('public/models/tajweed-v2', { recursive: true })
for (const f of ['onnx/model-int8.onnx', 'onnx/model-fp32.onnx', 'config.json']) {
  const out = 'public/models/tajweed-v2/' + f.split('/').pop()
  if (existsSync(out)) { console.log('ada', out); continue }
  const r = await fetch(base + f)
  if (!r.ok) throw new Error(`${f}: HTTP ${r.status}`)
  writeFileSync(out, Buffer.from(await r.arrayBuffer()))
  console.log('unduh', out)
}
