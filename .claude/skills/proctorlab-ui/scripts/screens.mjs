// Screenshots of web app pages, signed in, in the light and the dark theme, at desktop and phone width: for reviewing
// UI work with your own eyes. Needs the stack running (web app on :5173) and `npm install` in infra/k6 (puppeteer-core).
//
//   node .claude/skills/proctorlab-ui/scripts/screens.mjs <out dir> [user=teacher1] [path ...]
//   node .claude/skills/proctorlab-ui/scripts/screens.mjs /tmp/shots teacher1 / /exams /environments
//
// Writes <out>/<name>-<light|dark>-<desktop|phone>.png and prints page errors.
import { mkdirSync } from 'node:fs'
import { createRequire } from 'node:module'
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../../..')
const { default: puppeteer } = await import(pathToFileURL(createRequire(path.join(root, 'infra/k6/package.json')).resolve('puppeteer-core')).href)

const [out, user = 'teacher1', ...paths] = process.argv.slice(2)
if (!out) {
  console.error('usage: node screens.mjs <out dir> [user] [path ...]')
  process.exit(1)
}
const WEB = process.env.WEB ?? 'http://localhost:5173'
const CHROME = process.env.CHROME ?? '/usr/bin/google-chrome'
mkdirSync(out, { recursive: true })

const browser = await puppeteer.launch({ executablePath: CHROME, headless: true, args: ['--no-sandbox'] })
const page = await (await browser.createBrowserContext()).newPage()
const errors = []
page.on('pageerror', (e) => errors.push(e.message))
page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text().slice(0, 200)) })
await page.setViewport({ width: 1440, height: 900 })
await page.goto(WEB, { waitUntil: 'networkidle0' })
await page.evaluate(() => [...document.querySelectorAll('button')].find((b) => /sign in/i.test(b.textContent))?.click())
await page.waitForSelector('#username', { timeout: 15000 })
await page.type('#username', user)
await page.type('#password', process.env.PASSWORD ?? user)
await Promise.all([page.waitForNavigation(), page.click('#kc-login')])
await page.waitForFunction(() => !location.search.includes('code='), { timeout: 20000 })

for (const route of paths.length ? paths : ['/']) {
  const name = route === '/' ? 'home' : route.replace(/^\//, '').replace(/[^a-z0-9]+/gi, '-')
  for (const scheme of ['light', 'dark']) {
    await page.emulateMediaFeatures([{ name: 'prefers-color-scheme', value: scheme }])
    // An explicit choice saved by the app's theme switch wins over the system setting: set it too.
    await page.evaluate((s) => { try { localStorage.setItem('proctorlab-theme', s) } catch { /* none */ } }, scheme)
    for (const [device, width, height] of [['desktop', 1440, 900], ['phone', 390, 844]]) {
      await page.setViewport({ width, height })
      await page.goto(WEB + route, { waitUntil: 'networkidle0' })
      await new Promise((r) => setTimeout(r, 600))
      const file = path.join(out, `${name}-${scheme}-${device}.png`)
      await page.screenshot({ path: file, fullPage: true })
      console.log(file)
    }
  }
}
console.log(errors.length ? `page errors:\n  ${[...new Set(errors)].join('\n  ')}` : 'page errors: none')
await browser.close()
