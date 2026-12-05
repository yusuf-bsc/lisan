import { defineConfig, type Plugin } from 'vite'
import { mkdirSync, writeFileSync } from 'node:fs'

// SharedArrayBuffer + ORT threads need crossOriginIsolated. Mirrored in vercel.json for production.
const isolation = {
  'Cross-Origin-Opener-Policy': 'same-origin',
  'Cross-Origin-Embedder-Policy': 'require-corp',
}

// Dev-only: bench pages (desktop and phone via adb reverse) POST their JSON here so results land in the repo.
const resultsSink: Plugin = {
  name: 'results-sink',
  configureServer(server) {
    server.middlewares.use('/__results', (req, res) => {
      const name = new URL(req.url ?? '', 'http://x').searchParams.get('name') ?? 'result'
      if (req.method !== 'POST' || !/^[\w.-]{1,80}$/.test(name)) { res.statusCode = 400; res.end(); return }
      let body = ''
      req.on('data', (c) => { body += c })
      req.on('end', () => {
        mkdirSync('.cache/results', { recursive: true })
        writeFileSync(`.cache/results/${name}.json`, body)
        res.end('ok')
      })
    })
  },
}

export default defineConfig({
  server: { headers: isolation, port: 5173, strictPort: true },
  preview: { headers: isolation, port: 5173, strictPort: true },
  worker: { format: 'es' },
  optimizeDeps: { exclude: ['onnxruntime-web'] },
  plugins: [resultsSink],
})
