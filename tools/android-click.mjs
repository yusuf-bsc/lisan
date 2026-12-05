// Operates the spike page on the phone over CDP (adb forward tcp:9222 localabstract:chrome_devtools_remote).
// CDP input events are trusted, so they count as the user gesture an AudioContext needs.
//   node tools/android-click.mjs "#route=speaker" "#window=1" "#config=wasm-int8-4" "#audioOut"
import { chromium } from 'playwright-core'
const browser = await chromium.connectOverCDP('http://localhost:9222')
const page = browser.contexts().flatMap((c) => c.pages()).find((p) => p.url().includes('localhost:5173'))
if (!page) throw new Error('spike page not open on the phone')
for (const a of process.argv.slice(2)) {
  const [sel, value] = a.split('=')
  if (value !== undefined) await page.selectOption(sel, value)
  else await page.click(sel)
  console.log('ok', a)
}
await browser.close().catch(() => {})
