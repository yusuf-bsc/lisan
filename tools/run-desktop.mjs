// Drives the spike page in desktop Edge (Chromium) and waits until it has saved its result JSON.
//   npm run dev   (separately)
//   node tools/run-desktop.mjs bench|agreement|audioOut|soak [extra query, e.g. "runs=20"]
import { chromium } from 'playwright-core'

const [task = 'bench', extra = ''] = process.argv.slice(2)
const button = { bench: 'bench', agreement: 'agree', audioOut: 'audioOut', soak: 'soak' }[task]
if (!button) throw new Error('task: bench | agreement | audioOut | soak')
const browser = await chromium.launch({
  channel: 'msedge',
  headless: !process.env.HEADED,
  args: ['--enable-unsafe-webgpu', '--use-fake-ui-for-media-stream'],
})
const page = await browser.newPage()
page.on('pageerror', (e) => console.log('[pageerror]', e.message))
page.on('console', (m) => { if (m.type() === 'error') console.log('[console]', m.text()) })
await page.goto(`http://localhost:5173/?device=desktop&debug=1&${extra}`)
await page.click(`#${button}`) // a real click: counts as the user gesture AudioContext needs
let seen = 0
for (;;) {
  const text = await page.textContent('#log')
  if (text.length > seen) { process.stdout.write(text.slice(seen)); seen = text.length }
  const tail = text.split('\n').slice(-3).join('\n')
  if (task === 'agreement' ? /^(selesai kesesuaian|ERROR )/m.test(tail) : /^(tersimpan:|gagal simpan|ERROR )/m.test(tail)) break
  await page.waitForTimeout(1000)
}
await browser.close()
