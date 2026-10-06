// Drives the real Secure Client (headless Electron) through a whole exam against the running stack, with a video file as
// the camera, and waits for proctoring events: the way to check camera detection or the client end to end.
//
//   node .claude/skills/proctorlab-verify/scripts/secure-client-e2e.mjs <video.y4m> <EVENT[,EVENT]> [seconds=90]
//
// The video needs a face looking at the camera during its first ~30 s (check-in photos and gaze calibration). Make one from
// still images with ffmpeg, e.g. a face for 34 s then a phone:
//   ffmpeg -loop 1 -t 34 -r 15 -i face.jpg -loop 1 -t 40 -r 15 -i phone.jpg \
//     -filter_complex "[0:v][1:v]concat=n=2:v=1,format=yuv420p" mix.y4m
// PHONE=1: the check-in with the phone instead of the webcam: the exam starts by itself when every check passes. A headless
// phone (phone-checkin-e2e.mjs) types the code the client shows; the video's face must be person C of platform-api's test
// photos, the one the phone's selfie shows:
//   ffmpeg -loop 1 -t 60 -r 15 -i platform-api/src/test/resources/verification/person-c-front.jpg -vf "scale=-2:480,pad=640:480:(ow-iw)/2:0,format=yuv420p" c.y4m
//   PHONE=1 node .claude/skills/proctorlab-verify/scripts/secure-client-e2e.mjs c.y4m - 5
// Needs: the stack (`docker compose --profile app up -d`), `npm run build:client`, `npm install` in infra/k6 (puppeteer-core).
// Creates an exam named "E2E check …" for student1: remove those afterwards (see the proctorlab-stack skill).
import { execFileSync, spawn } from 'node:child_process'
import { createRequire } from 'node:module'
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../../..')
const { default: puppeteer } = await import(pathToFileURL(createRequire(path.join(root, 'infra/k6/package.json')).resolve('puppeteer-core')).href)
const [VIDEO, wanted, seconds = '90'] = process.argv.slice(2)
if (!VIDEO || !wanted) {
  console.error('usage: node secure-client-e2e.mjs <video.y4m> <EVENT[,EVENT]> [seconds]')
  process.exit(1)
}
// "-": no event to wait for (e.g. only the check-in).
const WANT = wanted === '-' ? [] : wanted.split(',')
const APP = path.join(root, 'apps/exam-client')
const ELECTRON = path.join(root, 'node_modules/electron/dist/electron')
const API = process.env.API ?? 'http://localhost:8000'
const KC = process.env.KC ?? 'http://localhost:8081'
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const t0 = Date.now()
const log = (...a) => console.log(`[${((Date.now() - t0) / 1000).toFixed(1).padStart(5)} s]`, ...a)
const token = async (u) => (await (await fetch(`${KC}/realms/proctorlab/protocol/openid-connect/token`, { method: 'POST', body: new URLSearchParams({ grant_type: 'password', client_id: 'dev-cli', username: u, password: u }) })).json()).access_token
async function call(user, method, p, body) {
  const r = await fetch(API + p, { method, headers: { Authorization: `Bearer ${await token(user)}`, 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })
  const t = await r.text()
  if (r.status >= 300) throw new Error(`${method} ${p} ${r.status} ${t}`)
  return t ? JSON.parse(t) : null
}

const PHONE = process.env.PHONE === '1'
/** SHOTS=<dir>: screenshots of the client's check-in screens. */
const shot = async (name) => process.env.SHOTS && page.screenshot({ path: path.join(process.env.SHOTS, `client-${name}.png`) })
const exam = await call('teacher1', 'POST', '/api/exams', { title: `E2E check ${new Date().toISOString().slice(11, 19)}`, durationMinutes: 30, securityLevel: 'SECURE_CLIENT',
  checkIn: PHONE ? { approval: 'AUTOMATIC', roomScan: true } : { approval: 'PROCTOR', roomScan: false } })
await call('teacher1', 'POST', `/api/exams/${exam.id}/items`, { points: 1, content: { type: 'MCQ', prompt: 'Pick A', multipleAnswers: false, options: [{ id: 'a', text: 'A', correct: true }, { id: 'b', text: 'B', correct: false }] } })
const session = await call('teacher1', 'POST', `/api/exams/${exam.id}/sessions`, { startsAt: new Date(Date.now() - 60_000).toISOString(), endsAt: new Date(Date.now() + 3_600_000).toISOString() })
const { accessCode } = await call('teacher1', 'GET', `/api/sessions/${session.id}`)
await call('teacher1', 'POST', `/api/sessions/${session.id}/candidates`, { emails: ['student1@proctorlab.test'] })
const { launchUrl } = await call('student1', 'POST', `/api/sessions/${session.id}/launch-ticket`)

const env = { ...process.env, PROCTORLAB_FAKE_MEDIA: '1' }
delete env.ELECTRON_RUN_AS_NODE
const child = spawn(ELECTRON, [APP, '--ozone-platform=headless', '--screen-info={0,0 1280x800}', '--remote-debugging-port=9333', `--use-file-for-fake-video-capture=${path.resolve(VIDEO)}`, launchUrl], { env, stdio: 'ignore' })
const cleanup = () => { try { child.kill('SIGKILL') } catch { /* gone */ } }
process.on('exit', cleanup)
let browser
for (let i = 0; i < 75 && !browser; i++) { browser = await puppeteer.connect({ browserURL: 'http://127.0.0.1:9333', defaultViewport: null }).catch(() => undefined); if (!browser) await sleep(200) }
let page
for (let i = 0; i < 50 && !page; i++) { page = (await browser.pages()).find((p) => p.url().startsWith('app://')); if (!page) await sleep(200) }
const errors = []
page.on('pageerror', (e) => errors.push(e.message))
const click = (t) => page.evaluate((x) => [...document.querySelectorAll('button')].find((b) => b.textContent.trim() === x && !b.disabled)?.click(), t)
const waitText = (t, ms = 40000) => page.waitForFunction((x) => document.body.innerText.includes(x), { timeout: ms }, t)
const waitButton = (t) => page.waitForFunction((x) => [...document.querySelectorAll('button')].some((b) => b.textContent.trim() === x && !b.disabled), { timeout: 30000 }, t)

await page.waitForFunction(() => [...document.querySelectorAll('[data-check]')].length >= 5 && [...document.querySelectorAll('[data-check]')].every((r) => r.dataset.ok === 'true'), { timeout: 30000 })
await page.type('#access-code', accessCode)
await page.click('button[type=submit]')
await waitText('What ProctorLab checks'); await page.click('#consent'); await click('Continue')
await waitText('Continue on your phone')
const attemptId = (await call('student1', 'GET', '/api/my/sessions')).find((s) => s.sessionId === session.id).attemptId
if (PHONE) {
  // The code on the client's screen, typed on a headless phone that then does the whole phone part.
  await page.waitForFunction(() => [...document.querySelectorAll('.font-mono')].some((e) => /^[0-9A-Z]{4}-[0-9A-Z]{4}$/.test(e.textContent.trim())), { timeout: 15000 })
  const code = await page.evaluate(() => [...document.querySelectorAll('.font-mono')].map((e) => e.textContent.trim()).find((t) => /^[0-9A-Z]{4}-[0-9A-Z]{4}$/.test(t)))
  log(`the client shows the code ${code}; the phone checks in`)
  await shot('phone')
  const phone = spawn(process.execPath, [path.join(path.dirname(fileURLToPath(import.meta.url)), 'phone-checkin-e2e.mjs')], { env: { ...process.env, CODE: code }, stdio: 'inherit' })
  // Halfway through the phone's part: the client's live progress.
  setTimeout(() => void shot('phone-progress').catch(() => undefined), 8000)
  const exit = await new Promise((resolve) => phone.on('exit', resolve))
  if (exit !== 0) { log('FAIL: the phone did not finish'); cleanup(); process.exit(1) }
  await waitText('Is it you at the computer?', 20000)
  log('the client moved on by itself: face at the computer')
  await waitButton('Check my face'); await sleep(500); await click('Check my face')
  await waitButton('Continue').catch(async () => { log('FAIL at the face check:', await page.evaluate(() => document.body.innerText)); cleanup(); process.exit(1) })
  await shot('face')
  await click('Continue')
  await waitText('Calibration'); await waitButton('Start the calibration'); await click('Start the calibration')
  await waitText('Monitored', 60000)
  log('the exam started by itself')
} else {
  await click('I cannot use a phone: use this computer\'s camera instead')
  for (const step of ['Take a selfie', 'Show your student ID']) {
    await waitText(step); await waitButton('Take the photo'); await sleep(300); await click('Take the photo'); await waitButton('Use this photo'); await click('Use this photo')
  }
  await waitText('Calibration'); await waitButton('Start the calibration'); await click('Start the calibration')
  await waitText('A proctor is checking your photos', 60000)
  await call('teacher1', 'POST', `/api/attempts/${attemptId}/checkin/approve`)
  await waitText('Monitored', 30000)
}
log(`exam running (attempt ${attemptId}); waiting up to ${seconds} s for ${WANT.join(', ')}`)

const tree = (pid) => {
  const rows = execFileSync('ps', ['-eo', 'pid=,ppid=,cputimes=']).toString().trim().split('\n').map((l) => l.trim().split(/\s+/).map(Number))
  const kids = new Set([pid])
  for (let grew = true; grew;) { grew = false; for (const [p, pp] of rows) if (kids.has(pp) && !kids.has(p)) { kids.add(p); grew = true } }
  return rows.filter(([p]) => kids.has(p)).reduce((s, [, , c]) => s + c, 0)
}
const cpu0 = tree(child.pid)
const start = Date.now()
let events = []
while (Date.now() - start < Number(seconds) * 1000) {
  events = await call('teacher1', 'GET', `/api/attempts/${attemptId}/events`)
  if (WANT.every((w) => events.some((e) => e.type === w))) break
  await sleep(1000)
}
const elapsed = (Date.now() - start) / 1000
for (const e of events) log(e.severity.padEnd(6), e.type.padEnd(20), JSON.stringify(e.data), e.evidenceId ? 'photo' : '')
log(`CPU of the Secure Client: ${(((tree(child.pid) - cpu0) / elapsed) * 100).toFixed(0)} % of one core over ${elapsed.toFixed(0)} s`)
log('page errors:', errors.length ? errors : 'none')
const ok = WANT.every((w) => events.some((e) => e.type === w))
log(ok ? 'PASS' : 'FAIL')
cleanup()
process.exit(ok ? 0 : 1)
