// Drives the mobile check-in end to end against the running stack: a Secure Client attempt pairs a phone (through the API),
// a headless Chrome sized like a phone opens the QR link over HTTPS and goes through the selfie, the document and the room,
// with photos from platform-api's test resources shown to the page as its camera; then the "computer" checks the face at
// the desk and completes the check-in, and the exam starts by itself. Screenshots of every phone screen, light and dark.
//
//   node .claude/skills/proctorlab-verify/scripts/phone-checkin-e2e.mjs [screenshots dir]
//   FALLBACK=1 node …   the same over plain HTTP (port 5173): no live camera, the photos go through the file picker
//   APPROVAL=PROCTOR node …   an exam where a proctor approves: the check-in is left pending, for the session page
//   CODE=K7M2-Q9XD node …   only the phone, with the code a real Secure Client shows (secure-client-e2e.mjs with PHONE=1)
//
// Needs: the stack with phone-https (`docker compose --profile app up -d`), Chrome, `npm install` in infra/k6 (puppeteer-core).
// Creates an exam named "E2E check …" for student1: remove those afterwards (see the proctorlab-stack skill).
import { mkdirSync, readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../../..')
const { default: puppeteer } = await import(pathToFileURL(createRequire(path.join(root, 'infra/k6/package.json')).resolve('puppeteer-core')).href)
const [out] = process.argv.slice(2)
const API = process.env.API ?? 'http://localhost:8000'
const KC = process.env.KC ?? 'http://localhost:8081'
const CHROME = process.env.CHROME ?? '/usr/bin/google-chrome'
const FALLBACK = process.env.FALLBACK === '1'
const CODE = process.env.CODE
const APPROVAL = process.env.APPROVAL ?? 'AUTOMATIC'
const PHONE_WEB = process.env.PHONE_WEB ?? 'https://localhost:8443'
const PHOTOS = path.join(root, 'platform-api/src/test/resources/verification')
const t0 = Date.now()
const log = (...a) => console.log(`[${((Date.now() - t0) / 1000).toFixed(1).padStart(5)} s]`, ...a)
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
if (out) mkdirSync(out, { recursive: true })

const token = async (u) => (await (await fetch(`${KC}/realms/proctorlab/protocol/openid-connect/token`, { method: 'POST', body: new URLSearchParams({ grant_type: 'password', client_id: 'dev-cli', username: u, password: u }) })).json()).access_token
async function call(auth, method, p, body) {
  const bearer = auth.startsWith('ey') ? auth : await token(auth)
  const isForm = body instanceof FormData
  const r = await fetch(API + p, { method, headers: { Authorization: `Bearer ${bearer}`, ...(isForm || !body ? {} : { 'Content-Type': 'application/json' }) }, body: isForm ? body : body && JSON.stringify(body) })
  const t = await r.text()
  if (r.status >= 300) throw new Error(`${method} ${p} ${r.status} ${t}`)
  return t ? JSON.parse(t) : null
}

// ── The computer: an exam that starts by itself when every check passes, and a Secure Client attempt ──
// (With CODE, the Secure Client is the real one, run by secure-client-e2e.mjs: this script is only the phone.)
let client, attempt, pairing
if (!CODE) {
  const READY = { clientVersion: '0.1.0', os: 'Linux', displays: 1, blockedApps: [], virtualMachine: false, virtualCamera: false, camera: true, microphone: true }
  const exam = await call('teacher1', 'POST', '/api/exams', { title: `E2E check ${new Date().toISOString().slice(11, 19)}`, durationMinutes: 30, securityLevel: 'SECURE_CLIENT', checkIn: { approval: APPROVAL, roomScan: true } })
  await call('teacher1', 'POST', `/api/exams/${exam.id}/items`, { points: 1, content: { type: 'MCQ', prompt: 'Pick A', multipleAnswers: false, options: [{ id: 'a', text: 'A', correct: true }, { id: 'b', text: 'B', correct: false }] } })
  const session = await call('teacher1', 'POST', `/api/exams/${exam.id}/sessions`, { startsAt: new Date(Date.now() - 60_000).toISOString(), endsAt: new Date(Date.now() + 3_600_000).toISOString() })
  const { accessCode } = await call('teacher1', 'GET', `/api/sessions/${session.id}`)
  await call('teacher1', 'POST', `/api/sessions/${session.id}/candidates`, { emails: ['student1@proctorlab.test'] })
  const { ticket } = await call('student1', 'POST', `/api/sessions/${session.id}/launch-ticket`)
  client = (await (await fetch(`${API}/api/client/tokens`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ ticket }) })).json()).token
  attempt = await call(client, 'POST', '/api/client/attempts', { accessCode, systemCheck: READY })
  pairing = await call(client, 'POST', `/api/attempts/${attempt.id}/checkin/mobile`)
  log(`session ${session.id}, attempt ${attempt.id} paired: code ${pairing.code}, ${pairing.url}`)
}

// ── The phone ──
const browser = await puppeteer.launch({ executablePath: CHROME, headless: true, args: ['--no-sandbox', '--ignore-certificate-errors'] })
const context = await browser.createBrowserContext()
const page = await context.newPage()
const errors = []
page.on('pageerror', (e) => errors.push(e.message))
// MediaPipe logs its start-up ("Created TensorFlow Lite XNNPACK delegate") as an error.
page.on('console', (m) => { if (m.type() === 'error' && !m.text().includes('XNNPACK')) errors.push(m.text().slice(0, 200)) })
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true })
await page.setUserAgent('Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0 Mobile Safari/537.36')

// The camera: a canvas showing what the script chooses (a photo, mirrored, cropped, or a made-up card on a desk).
await page.evaluateOnNewDocument(() => {
  const canvas = document.createElement('canvas')
  canvas.width = 720
  canvas.height = 960
  const ctx = canvas.getContext('2d')
  let scene = { image: null, mirror: false, crop: [0, 0, 1, 1], card: false, overlay: null }
  const load = async (src) => {
    const image = new Image()
    image.src = src
    await image.decode()
    return image
  }
  // overlay: another photo put into the scene, e.g. a phone left in the room ({ src, x, y, width } in fractions).
  window.__scene = async ({ src, mirror = false, crop = [0, 0, 1, 1], card = false, overlay = null }) => {
    scene = { image: await load(src), mirror, crop, card, overlay: overlay && { ...overlay, image: await load(overlay.src) } }
  }
  const cover = (image, crop, x, y, w, h) => {
    const [cx, cy, cw, ch] = [crop[0] * image.width, crop[1] * image.height, crop[2] * image.width, crop[3] * image.height]
    const scale = Math.max(w / cw, h / ch)
    const sw = w / scale
    const sh = h / scale
    ctx.drawImage(image, cx + (cw - sw) / 2, cy + (ch - sh) / 2, sw, sh, x, y, w, h)
  }
  setInterval(() => {
    ctx.save()
    ctx.fillStyle = '#5b4636'
    ctx.fillRect(0, 0, 720, 960)
    if (scene.image && scene.card) {
      // An ID-1 card filling the document frame (86 % of the width, centred), the portrait on its left.
      const w = 720 * 0.86, h = w / (85.6 / 54), x = 720 * 0.07, y = 480 - h / 2
      ctx.fillStyle = '#e8eef4'; ctx.beginPath(); ctx.roundRect(x, y, w, h, 18); ctx.fill()
      ctx.fillStyle = '#1f3a5f'; ctx.fillRect(x, y, w, 56)
      ctx.fillStyle = '#fff'; ctx.font = 'bold 26px sans-serif'; ctx.fillText('SPECIMEN IDENTITY CARD', x + 24, y + 38)
      cover(scene.image, [0.1, 0, 0.8, 0.75], x + 28, y + 76, 180, 220)
      ctx.fillStyle = '#26323f'; ctx.font = '22px sans-serif'
      ;['Surname: SPECIMEN', 'Given names: TEST', 'Born: 01.01.2000', 'No: X0000000'].forEach((t, i) => ctx.fillText(t, x + 240, y + 120 + i * 46))
    } else if (scene.image) {
      if (scene.mirror) { ctx.translate(720, 0); ctx.scale(-1, 1) }
      cover(scene.image, scene.crop, 0, 0, 720, 960)
      const o = scene.overlay
      if (o) ctx.drawImage(o.image, o.x * 720, o.y * 960, o.width * 720, (o.width * 720 * o.image.height) / o.image.width)
    }
    ctx.restore()
  }, 66)
  // The picture now, as a photo from the phone's camera app (the fallback's file picker).
  window.__snapshot = () => new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.9))
  // A new stream for every request, as a real camera gives: each step stops its own when it ends.
  if (navigator.mediaDevices) navigator.mediaDevices.getUserMedia = async () => canvas.captureStream(15)
})

const photo = (name) => `data:image/jpeg;base64,${readFileSync(path.join(PHOTOS, name)).toString('base64')}`
const scene = (s) => page.evaluate((x) => window.__scene(x), s)
const text = () => page.evaluate(() => document.body.innerText)
const waitText = (t, ms = 30000) => page.waitForFunction((x) => document.body.innerText.includes(x), { timeout: ms }, t)
const button = (t) => page.waitForFunction((x) => [...document.querySelectorAll('button')].find((b) => b.textContent.trim().startsWith(x) && !b.disabled), { timeout: 30000 }, t)
const click = async (t) => { await button(t); await page.evaluate((x) => [...document.querySelectorAll('button')].find((b) => b.textContent.trim().startsWith(x) && !b.disabled).click(), t) }
let shot = 0
async function snap(name) {
  if (!out) return
  shot++
  for (const theme of ['light', 'dark']) {
    await page.emulateMediaFeatures([{ name: 'prefers-color-scheme', value: theme }])
    await sleep(200)
    await page.screenshot({ path: path.join(out, `${String(shot).padStart(2, '0')}-${name}-${theme}.png`) })
  }
}

// The code entry, as a phone that did not scan the QR code sees it (its own tab, before the real pairing is used).
if (!CODE) {
  const codePage = await (await browser.createBrowserContext()).newPage()
  await codePage.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true })
  await codePage.goto(new URL('/checkin', pairing.url).href, { waitUntil: 'networkidle0' })
  await codePage.type('#checkin-code', 'k7m2')
  if (out) for (const theme of ['light', 'dark']) {
    await codePage.emulateMediaFeatures([{ name: 'prefers-color-scheme', value: theme }])
    await sleep(200)
    await codePage.screenshot({ path: path.join(out, `00-code-${theme}.png`) })
}
  await codePage.close()
}

// Fallback: the same page over plain HTTP, where the browser gives no camera.
const phoneUrl = CODE ? undefined : FALLBACK ? pairing.url.replace(/^https:\/\/([^:/]+):8443/, 'http://$1:5173') : pairing.url
if (CODE) {
  // The code read on the Secure Client's screen, typed on the phone.
  await page.goto(`${PHONE_WEB}/checkin`, { waitUntil: 'networkidle0' })
  await page.type('#checkin-code', CODE)
  await click('Continue')
} else {
  await page.goto(phoneUrl, { waitUntil: 'networkidle0' })
}
await waitText('Hello')
if (new URL(page.url()).pathname !== '/checkin') throw new Error(`the secret stayed in the address bar: ${page.url()}`)
await snap('welcome')
await click('Start')

/** Fallback: the phone's camera app "takes" the scene, given to the page's file input. */
async function picked(view) {
  await scene(view)
  await sleep(200)
  await page.waitForSelector('input[type=file]')
  await page.evaluate(async () => {
    const data = new DataTransfer()
    data.items.add(new File([await window.__snapshot()], 'photo.jpg', { type: 'image/jpeg' }))
    const input = document.querySelector('input[type=file]')
    input.files = data.files
    input.dispatchEvent(new Event('change', { bubbles: true }))
  })
  await sleep(300)
}
/** A photo of the scene: with the shutter button, or through the file picker. */
async function capture(view) {
  if (FALLBACK) return picked(view)
  await scene(view)
  await sleep(600)
  await click('Take the photo')
}

// Selfie: the photo taken by itself when the face is straight, then turned one way and the other.
// Held at arm's length: the face in the oval (the portrait is cropped around it).
const front = { src: photo('person-c-front.jpg'), crop: [0.27, 0, 0.44, 0.47] }
if (FALLBACK) {
  await waitText('Photo 1 of 3')
  await snap('selfie-fallback')
  await picked(front)
  await waitText('Photo 2 of 3')
  await picked({ src: photo('person-c-turned.jpg') })
  await waitText('Photo 3 of 3')
  await picked({ src: photo('person-c-turned.jpg'), mirror: true })
} else {
  await scene(front)
  await waitText('Hold still', 30000).catch(async () => { throw new Error(`no face guidance: ${await text()}`) })
  await snap('selfie-live')
  await waitText('Turn your head to one side', 15000)
  log('selfie: front photo taken by itself')
  await scene({ src: photo('person-c-turned.jpg') })
  await waitText('Now turn it to the other side', 15000).catch(async () => { throw new Error(`first turn not taken: ${await text()}`) })
  await scene({ src: photo('person-c-turned.jpg'), mirror: true })
}
await waitText('It is you, and you are live', 30000).catch(async () => { throw new Error(`selfie not passed: ${await text()}`) })
log('selfie: passed')
await snap('selfie-passed')
await click('Continue')

// Document: a card in the frame, the photo checked against the selfie.
await waitText('Your identity document')
if (!FALLBACK) {
  await scene({ src: photo('person-c-front.jpg'), card: true })
  await sleep(800)
  await snap('document-frame')
}
await capture({ src: photo('person-c-front.jpg'), card: true })
await button('Use this photo')
await snap('document-preview')
await click('Use this photo')
await waitText('Continue', 30000)
log(`document: ${(await text()).includes('matches your selfie') ? 'passed' : 'NOT passed: ' + (await text())}`)
await snap('document-checked')
await click('Continue')

// The room: the right wall first shows a phone (refused, outlined), then the views pass.
const views = {
  'The wall in front of you': [{ src: photo('room-empty.jpg') }],
  'The wall to your right': [
    { src: photo('room-empty.jpg'), mirror: true, overlay: { src: photo('room-phone.jpg'), x: 0.3, y: 0.62, width: 0.62 } },
    { src: photo('room-empty.jpg'), mirror: true },
  ],
  'The wall behind you': [{ src: photo('room-empty.jpg'), crop: [0, 0, 0.55, 1] }],
  'The wall to your left': [{ src: photo('room-empty.jpg'), crop: [0.45, 0, 0.55, 1], mirror: true }],
  'Your desk': [{ src: photo('room-empty.jpg'), crop: [0.2, 0.45, 0.6, 0.55] }],
}
for (const [title, takes] of Object.entries(views)) {
  await waitText(title)
  for (const [i, view] of takes.entries()) {
    if (title === 'The wall in front of you' && !FALLBACK) {
      await scene(view)
      await sleep(600)
      await snap('room-live')
    }
    await capture(view)
    await page.waitForFunction(() => /Nothing to remove here|Take this photo again|A proctor will look/.test(document.body.innerText), { timeout: 30000 })
    const failed = (await text()).includes('Take this photo again')
    log(`room, ${title}: ${failed ? 'refused' : 'passed'}`)
    if (failed) {
      await snap('room-refused')
      if (i === takes.length - 1) throw new Error(`refused: ${await text()}`)
      await click('Take it again')
    }
  }
  if (title === 'Your desk') await snap('room-passed')
  await click((await text()).includes('Finish') ? 'Finish' : 'Next')
}
await waitText('Done on your phone', 30000)
await snap('done')
log('phone: done')
if (CODE) {
  await browser.close()
  if (errors.length) console.log('page errors:\n  ' + [...new Set(errors)].join('\n  '))
  process.exit(0)
}

// ── The computer again: the face at the desk, then consent and calibration: the exam starts by itself ──
const desk = new FormData()
desk.append('photo', new Blob([readFileSync(path.join(PHOTOS, 'person-c-turned.jpg'))], { type: 'image/jpeg' }), 'desk.jpg')
const deskFace = await call(client, 'POST', `/api/attempts/${attempt.id}/checkin/desk-face`, desk)
log(`desk face: ${deskFace.status} (${deskFace.score?.toFixed(2)})`)
const CALIBRATION = { points: ['CENTER', 'TOP_LEFT', 'TOP_RIGHT', 'BOTTOM_LEFT', 'BOTTOM_RIGHT'].map((target, i) => ({ target, yaw: [0, -12, 12, -12, 12][i], pitch: [0, 8, 8, -8, -8][i], eyeX: [0, -0.3, 0.3, -0.3, 0.3][i], eyeY: [0, 0.2, 0.2, -0.2, -0.2][i] })) }
const checkIn = await call(client, 'PUT', `/api/attempts/${attempt.id}/checkin`, { consentVersion: '2026-11', calibration: CALIBRATION })
const after = await call(client, 'GET', `/api/attempts/${attempt.id}`)
log(`check-in ${checkIn.status} by ${checkIn.decidedBy}; attempt ${after.status}`)

await browser.close()
if (errors.length) console.log('page errors:\n  ' + [...new Set(errors)].join('\n  '))
const ok = APPROVAL === 'PROCTOR'
  ? checkIn.status === 'PENDING' && after.status === 'CHECKING_IN'
  : checkIn.status === 'APPROVED' && checkIn.decidedBy === 'AUTOMATIC' && after.status === 'IN_PROGRESS'
console.log(!ok ? 'FAILED' : APPROVAL === 'PROCTOR' ? 'OK: every check passed; the check-in waits for a proctor' : 'OK: the phone check-in passed and the exam started by itself')
process.exit(ok ? 0 : 1)
