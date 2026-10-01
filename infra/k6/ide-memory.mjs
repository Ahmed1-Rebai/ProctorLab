// What one real IDE costs, per environment template: starts a workspace container with the same limits as in an exam,
// opens its IDE in a real browser with a source file open (so the language server starts), waits, and reads the container's
// memory and the host's CPU use. Several IDEs of the same template cost about the same each.
//
//   node ide-memory.mjs <image> <file to open> [settleSeconds=60]
//   node ide-memory.mjs plt-test/java-maven:dev Calculator.java
import { execFileSync } from 'node:child_process'
import puppeteer from 'puppeteer-core'

const [image, file, settle = '60'] = process.argv.slice(2)
if (!image || !file) {
  console.error('usage: node ide-memory.mjs <image> <file> [settleSeconds]')
  process.exit(1)
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const name = `plt-ide-memory-${process.pid}`
const docker = (...args) => execFileSync('docker', args).toString().trim()
const stats = () => docker('stats', '--no-stream', '--format', '{{.MemUsage}}|{{.CPUPerc}}', name)
const mb = (usage) => {
  const m = usage.split('/')[0].trim().match(/^([\d.]+)(KiB|MiB|GiB)/)
  return Math.round(Number(m[1]) * { KiB: 1 / 1024, MiB: 1, GiB: 1024 }[m[2]])
}

docker('rm', '-f', name)
docker('run', '-d', '--name', name, '--memory', '1536m', '--memory-swap', '1536m', '--cpus', '1', '--pids-limit', '512', '--cap-drop', 'ALL',
  '--security-opt', 'no-new-privileges', '-p', '127.0.0.1::8080', image)
const port = docker('port', name, '8080/tcp').split(':').pop()
try {
  for (let i = 0; i < 120; i++) {
    try { docker('exec', name, 'curl', '-fsS', 'http://127.0.0.1:8080/healthz'); break } catch { await sleep(500) }
  }
  await sleep(3000)
  const idle = stats().split('|')
  const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: true, args: ['--no-sandbox', '--disable-gpu'] })
  const page = await (await browser.createBrowserContext()).newPage()
  await page.setViewport({ width: 1280, height: 800 })
  const opened = Date.now()
  await page.goto(`http://127.0.0.1:${port}/?folder=/home/coder/workspace`, { waitUntil: 'domcontentloaded' })
  await page.waitForSelector('.monaco-workbench', { timeout: 120_000 })
  const timeToEditor = Date.now() - opened
  await sleep(2500)
  await page.click('.monaco-workbench')
  await page.keyboard.down('Control'); await page.keyboard.press('KeyP'); await page.keyboard.up('Control')
  await sleep(800)
  await page.keyboard.type(file)
  await sleep(1200)
  await page.keyboard.press('Enter')
  const samples = []
  for (let t = 0; t < Number(settle); t += 10) {
    await sleep(10_000)
    samples.push(mb(stats().split('|')[0]))
  }
  const settled = stats().split('|')
  console.log(JSON.stringify({
    image,
    idleMb: mb(idle[0]),
    withIdeMb: mb(settled[0]),
    peakMb: Math.max(...samples),
    ceilingMb: 1536,
    timeToEditorMs: timeToEditor,
  }))
  await browser.close()
}
finally {
  docker('rm', '-f', name)
}
