// Reads the spike page log from Chrome on the phone (adb forward tcp:9222 localabstract:chrome_devtools_remote).
//   node tools/peek-android.mjs [reload-url]
import { chromium } from 'playwright-core'
const browser = await chromium.connectOverCDP('http://localhost:9222')
const pages = browser.contexts().flatMap((c) => c.pages())
let page = pages.find((p) => p.url().includes('localhost:5173')) ?? pages[0]
if (process.argv[2]) await page.goto(process.argv[2])
console.log('url:', page.url(), '| title:', await page.title())
console.log(await page.evaluate(() => `${document.getElementById('log')?.textContent ?? document.body.innerText.slice(0, 2000)}\nprogress: ${document.getElementById('progress')?.textContent}\noverlay:\n${document.getElementById('overlay')?.textContent}`))
await browser.close().catch(() => {})
