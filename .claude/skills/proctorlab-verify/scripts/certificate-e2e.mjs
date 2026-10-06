// Certificates end to end against the running stack: teacher1 gives an exam a pass mark and a certificate, student1 passes it
// in the browser, the certificate is issued, its PDF downloads, and its public page checks it. Screenshots (light and dark)
// of the certificate designer, the student's home page, the verification page, and the PDF itself (pdftoppm).
//
//   node .claude/skills/proctorlab-verify/scripts/certificate-e2e.mjs [screenshots dir]
//
// Needs: the stack (`docker compose --profile app up -d`), Chrome, `npm install` in infra/k6 (puppeteer-core), pdftoppm.
// Creates an exam named "E2E check …": remove those afterwards (see the proctorlab-stack skill).
import { execFileSync } from 'node:child_process'
import { mkdirSync, writeFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../../..')
const { default: puppeteer } = await import(pathToFileURL(createRequire(path.join(root, 'infra/k6/package.json')).resolve('puppeteer-core')).href)
const [out] = process.argv.slice(2)
const API = process.env.API ?? 'http://localhost:8000'
const KC = process.env.KC ?? 'http://localhost:8081'
const WEB = process.env.WEB ?? 'http://localhost:5173'
const CHROME = process.env.CHROME ?? '/usr/bin/google-chrome'
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const log = (...a) => console.log('·', ...a)
if (out) mkdirSync(out, { recursive: true })

const token = async (u) => (await (await fetch(`${KC}/realms/proctorlab/protocol/openid-connect/token`, { method: 'POST', body: new URLSearchParams({ grant_type: 'password', client_id: 'dev-cli', username: u, password: u }) })).json()).access_token
async function call(user, method, p, body) {
  const r = await fetch(API + p, { method, headers: { Authorization: `Bearer ${await token(user)}`, 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })
  const t = await r.text()
  if (r.status >= 300) throw new Error(`${method} ${p} ${r.status} ${t}`)
  return t ? JSON.parse(t) : null
}

// The exam: two questions (3 and 1 points), pass at 70 %, with a certificate.
const exam = await call('teacher1', 'POST', '/api/exams', { title: `E2E check ${new Date().toISOString().slice(11, 19)}`, description: 'Certificates.', durationMinutes: 30,
  securityLevel: 'BROWSER', result: { passingScore: 70, certificate: true } })
const option = (id, correct) => ({ id, text: `Option ${id}`, correct })
const q1 = await call('teacher1', 'POST', `/api/exams/${exam.id}/items`, { points: 3, content: { type: 'MCQ', prompt: 'Which keyword declares a constant in Java?', multipleAnswers: false, options: [option('a', false), option('b', true), option('c', false)] } })
await call('teacher1', 'POST', `/api/exams/${exam.id}/items`, { points: 1, content: { type: 'MCQ', prompt: 'Pick c', multipleAnswers: false, options: [option('a', false), option('b', false), option('c', true)] } })
const session = await call('teacher1', 'POST', `/api/exams/${exam.id}/sessions`, { startsAt: new Date(Date.now() - 60_000).toISOString(), endsAt: new Date(Date.now() + 3_600_000).toISOString() })
const { accessCode } = await call('teacher1', 'GET', `/api/sessions/${session.id}`)
await call('teacher1', 'POST', `/api/sessions/${session.id}/candidates`, { emails: ['student1@proctorlab.test'] })

// student1 answers the first question only: 3 of 4 points, 75 %.
const attempt = await call('student1', 'POST', `/api/sessions/${session.id}/attempts`, { accessCode })
await call('student1', 'PUT', `/api/attempts/${attempt.id}/answers/${q1.id}`, { selected: ['b'] })
await call('student1', 'POST', `/api/attempts/${attempt.id}/submit`)
let certificate
for (let i = 0; i < 20 && !certificate; i++) {
  certificate = await call('student1', 'GET', `/api/attempts/${attempt.id}/certificate`).catch(() => undefined)
  if (!certificate) await sleep(500)
}
if (!certificate) throw new Error('no certificate was issued')
log(`certificate ${certificate.code} issued (${certificate.percent} %), ${certificate.verifyUrl}`)

const verification = await (await fetch(`${API}/api/certificates/${certificate.code}`)).json()
const pdf = Buffer.from(await (await fetch(`${API}/api/certificates/${certificate.code}/pdf`)).arrayBuffer())
log(`public check: ${verification.candidateName}, ${verification.examTitle}; PDF ${pdf.length} bytes, ${pdf.subarray(0, 5).toString()}`)
if (out) {
  writeFileSync(path.join(out, 'certificate.pdf'), pdf)
  execFileSync('pdftoppm', ['-png', '-r', '110', '-singlefile', path.join(out, 'certificate.pdf'), path.join(out, '00-certificate')])
}

// The screens.
const browser = await puppeteer.launch({ executablePath: CHROME, headless: true, args: ['--no-sandbox'] })
const errors = []
async function signedIn(user) {
  const page = await (await browser.createBrowserContext()).newPage()
  page.on('pageerror', (e) => errors.push(e.message))
  page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text().slice(0, 200)) })
  await page.setViewport({ width: 1440, height: 1000 })
  await page.goto(WEB, { waitUntil: 'networkidle0' })
  await page.evaluate(() => [...document.querySelectorAll('button')].find((b) => /sign in/i.test(b.textContent))?.click())
  await page.waitForSelector('#username')
  await page.type('#username', user)
  await page.type('#password', user)
  await Promise.all([page.waitForNavigation(), page.click('#kc-login')])
  await page.waitForFunction(() => !location.search.includes('code='))
  return page
}
async function snap(page, name) {
  if (!out) return
  for (const theme of ['light', 'dark']) {
    await page.emulateMediaFeatures([{ name: 'prefers-color-scheme', value: theme }])
    await sleep(250)
    await page.screenshot({ path: path.join(out, `${name}-${theme}.png`) })
  }
}

const teacher = await signedIn('teacher1')
await teacher.goto(`${WEB}/exams/${exam.id}/certificate`, { waitUntil: 'networkidle0' })
await teacher.waitForSelector('[data-field="name"]')
await teacher.click('[data-field="name"]')
await sleep(300)
await snap(teacher, '01-designer')

const student = await signedIn('student1')
await student.goto(WEB, { waitUntil: 'networkidle0' })
await student.waitForFunction(() => document.body.innerText.includes('Your certificates'), { timeout: 15000 })
await sleep(500)
await snap(student, '02-student-home')

const visitor = await (await browser.createBrowserContext()).newPage()
visitor.on('pageerror', (e) => errors.push(e.message))
await visitor.setViewport({ width: 1100, height: 900 })
await visitor.goto(certificate.verifyUrl, { waitUntil: 'networkidle0' })
await visitor.waitForFunction(() => document.body.innerText.includes('Valid certificate'), { timeout: 15000 })
await snap(visitor, '03-verify')
await visitor.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true })
await visitor.reload({ waitUntil: 'networkidle0' })
await visitor.waitForFunction(() => document.body.innerText.includes('Valid certificate'), { timeout: 15000 })
await snap(visitor, '04-verify-phone')
await visitor.goto(`${WEB}/verify/PL-0000-0000-0000-0000`, { waitUntil: 'networkidle0' })
await visitor.waitForFunction(() => document.body.innerText.includes('No certificate has this ID'), { timeout: 15000 })
await snap(visitor, '05-verify-unknown')
await browser.close()

if (errors.length) console.log('page errors:\n  ' + [...new Set(errors)].join('\n  '))
console.log('OK: the certificate was issued, downloaded and verified')
