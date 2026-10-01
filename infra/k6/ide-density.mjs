// How many real IDEs fit on this machine. Opens the class's workspaces (claimed by class.js) one batch at a time in
// a real browser, each with a Java file open so that the language server runs, as a candidate working would. After
// every batch it looks at what the host has left, and stops adding IDEs when less than RESERVE_MB is free.
//
//   node ide-density.mjs [batch=5] [reserveMb=6000] [settleSeconds=60]
//
// Writes results/density.json: how long the editor took to appear for each candidate, and the memory and CPU of the
// workspaces once everything had settled.
import { execFileSync } from 'node:child_process'
import { readFileSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import puppeteer from 'puppeteer-core'

const here = dirname(fileURLToPath(import.meta.url))
const run = JSON.parse(readFileSync(join(here, 'run.json'), 'utf8'))
const BATCH = Number(process.argv[2] ?? 5)
const RESERVE_MB = Number(process.argv[3] ?? 6000)
const SETTLE = Number(process.argv[4] ?? 60)
const WEB = process.env.WEB ?? 'http://localhost:5173'
const CHROME = process.env.CHROME ?? '/usr/bin/google-chrome'
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const t0 = Date.now()
const log = (...a) => console.log(`[${((Date.now() - t0) / 1000).toFixed(0).padStart(4)} s]`, ...a)
const user = (i) => `load${String(i + 1).padStart(3, '0')}`
const availableMb = () => Number(readFileSync('/proc/meminfo', 'utf8').match(/MemAvailable:\s+(\d+)/)[1]) / 1024
const token = async (u) => (await (await fetch(`${run.keycloak}/realms/proctorlab/protocol/openid-connect/token`, { method: 'POST', body: new URLSearchParams({ grant_type: 'password', client_id: 'dev-cli', username: u, password: u }) })).json()).access_token
const api = async (t, method, path, body) => (await fetch(run.api + path, { method, headers: { Authorization: `Bearer ${t}`, 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })).json()
const toMb = (text) => { const m = text.match(/^([\d.]+)\s*(KiB|MiB|GiB)/); return m ? Number(m[1]) * { KiB: 1 / 1024, MiB: 1, GiB: 1024 }[m[2]] : 0 }
const stats = () => execFileSync('docker', ['stats', '--no-stream', '--format', '{{json .}}'], { timeout: 120_000 }).toString().trim().split('\n').map((l) => JSON.parse(l))
  .filter((c) => c.Name.startsWith('ws-')).map((c) => ({ name: c.Name, memMb: toMb(c.MemUsage.split('/')[0].trim()), cpu: parseFloat(c.CPUPerc) }))

const browser = await puppeteer.launch({ executablePath: CHROME, headless: true, args: ['--no-sandbox', '--disable-gpu', '--disable-dev-shm-usage'] })
const results = []
const pages = []

async function open(i) {
  const started = Date.now()
  const t = await token(user(i))
  const attempt = await api(t, 'POST', `/api/sessions/${run.class_.id}/attempts`, { accessCode: run.class_.accessCode })
  const page = await (await browser.createBrowserContext()).newPage()
  await page.setViewport({ width: 1280, height: 800 })
  await page.goto(WEB, { waitUntil: 'networkidle0' })
  await page.evaluate(() => [...document.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Sign in').click())
  await page.waitForSelector('#username')
  await page.type('#username', user(i))
  await page.type('#password', user(i))
  await Promise.all([page.waitForNavigation(), page.click('#kc-login')])
  await page.waitForFunction(() => !location.search.includes('code=') && document.querySelector('header'), { timeout: 60_000 })
  // What the candidate waits for: the page of the attempt until the editor is there.
  const opened = Date.now()
  await page.goto(`${WEB}/attempts/${attempt.id}`, { waitUntil: 'domcontentloaded' })
  await page.waitForSelector('[data-testid=ide-frame]', { timeout: 120_000 })
  const frame = await (await page.$('[data-testid=ide-frame]')).contentFrame()
  await frame.waitForSelector('.monaco-workbench', { timeout: 180_000 })
  const editor = Date.now() - opened
  await sleep(1500)
  await frame.click('.monaco-workbench')
  await page.keyboard.down('Control'); await page.keyboard.press('KeyP'); await page.keyboard.up('Control')
  await sleep(600)
  await page.keyboard.type('Calculator.java')
  await sleep(1000)
  await page.keyboard.press('Enter')
  pages[i] = page
  results.push({ candidate: user(i), timeToEditorMs: editor, signInMs: opened - started })
}

let opening = 0
for (let i = 0; i < run.classSize; i += BATCH) {
  const free = availableMb()
  if (free < RESERVE_MB) {
    log(`only ${free.toFixed(0)} MB left on the host: not adding more IDEs (${opening} are open)`)
    break
  }
  const batch = Array.from({ length: Math.min(BATCH, run.classSize - i) }, (_, k) => i + k)
  const settled = await Promise.allSettled(batch.map(open))
  opening += settled.filter((s) => s.status === 'fulfilled').length
  for (const s of settled) if (s.status === 'rejected') log('failed to open an IDE:', s.reason.message.split('\n')[0])
  log(`${opening} IDEs open; host has ${availableMb().toFixed(0)} MB left`)
}

log(`waiting ${SETTLE} s for the language servers to settle`)
await sleep(SETTLE * 1000)
const settled = stats()
const total = settled.reduce((s, c) => s + c.memMb, 0)
const summary = {
  idesOpen: opening,
  workspaces: settled.length,
  timeToEditorMs: Object.fromEntries(['min', 'median', 'p95', 'max'].map((q, k) => {
    const v = results.map((r) => r.timeToEditorMs).sort((a, b) => a - b)
    return [q, v.length ? [v[0], v[Math.floor(v.length / 2)], v[Math.min(v.length - 1, Math.ceil(v.length * 0.95) - 1)], v.at(-1)][k] : null]
  })),
  workspaceMemoryMb: { total: Math.round(total), average: Math.round(total / settled.length), highest: Math.round(Math.max(...settled.map((c) => c.memMb))), ceiling: 1536 },
  workspaceCpuPercent: { total: Math.round(settled.reduce((s, c) => s + c.cpu, 0)), average: Math.round(settled.reduce((s, c) => s + c.cpu, 0) / settled.length) },
  hostAvailableMb: Math.round(availableMb()),
  perCandidate: results,
}
writeFileSync(join(here, 'results', 'density.json'), JSON.stringify(summary, null, 2))
try { await pages[0].screenshot({ path: join(here, 'results', 'density-ide.png') }) } catch { /* no page */ }
console.log(JSON.stringify({ ...summary, perCandidate: undefined }, null, 2))
await browser.close()
