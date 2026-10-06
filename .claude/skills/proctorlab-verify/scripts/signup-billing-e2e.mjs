// Sign-up and payment end to end against the running stack, in Chrome: a new person creates an account on the ProctorLab
// sign-up page, confirms their email (read from Mailpit), chooses a password and creates their organization (a company);
// their first session is free, the second one is paid at the checkout (a declined card, then a card that asks for the bank's
// code), the invoice is downloaded and the receipt arrives by email. Screenshots of each page, light and dark.
//
//   node .claude/skills/proctorlab-verify/scripts/signup-billing-e2e.mjs [screenshots dir]
//
// Needs: the stack (`docker compose --profile app up -d`), Chrome, `npm install` in infra/k6 (puppeteer-core), pdftoppm.
// The account e2e-…@acme.test and its organization "E2E check Acme …" are removed at the end (KEEP=1 keeps them): its rows,
// its Keycloak user and group, its emails in Mailpit.
import { mkdirSync } from 'node:fs'
import { createRequire } from 'node:module'
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../../..')
const { default: puppeteer } = await import(pathToFileURL(createRequire(path.join(root, 'infra/k6/package.json')).resolve('puppeteer-core')).href)
const [out] = process.argv.slice(2)
const WEB = process.env.WEB ?? 'http://localhost:5173'
const MAILPIT = process.env.MAILPIT ?? 'http://localhost:8025'
const CHROME = process.env.CHROME ?? '/usr/bin/google-chrome'
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const log = (...a) => console.log('·', ...a)
if (out) mkdirSync(out, { recursive: true })

const stamp = Date.now().toString(36)
const email = `e2e-${stamp}@acme.test`
const password = `Pass-${stamp}-word`
const organization = `E2E check Acme ${stamp}`

const browser = await puppeteer.launch({ executablePath: CHROME, headless: true, args: ['--no-sandbox'] })
const page = await (await browser.createBrowserContext()).newPage()
const errors = []
page.on('pageerror', (e) => errors.push(e.message))
page.on('console', (m) => { if (m.type() === 'error' && !/favicon|401|403/.test(m.text())) errors.push(m.text().slice(0, 200)) })
await page.setViewport({ width: 1440, height: 900 })
async function snap(name) {
  if (!out) return
  for (const theme of ['light', 'dark']) {
    await page.emulateMediaFeatures([{ name: 'prefers-color-scheme', value: theme }])
    await sleep(250)
    await page.screenshot({ path: path.join(out, `${name}-${theme}.png`) })
  }
  await page.emulateMediaFeatures([{ name: 'prefers-color-scheme', value: 'light' }])
}
const clickText = (selector, text) => page.evaluate((s, t) => [...document.querySelectorAll(s)].find((e) => e.textContent.trim().startsWith(t))?.click(), selector, text)

// 1. The sign-up page, from the app's "Create an account".
await page.goto(WEB, { waitUntil: 'networkidle0' })
await clickText('button', 'Create an account')
await page.waitForSelector('#kc-register-form')
await page.type('#email', email)
await page.type('#firstName', 'Sami')
await page.type('#lastName', 'Trabelsi')
await Promise.all([page.waitForNavigation({ waitUntil: 'networkidle0' }), page.click('#kc-register-form input[type=submit]')])
await snap('01-verify-email')
log(`signed up as ${email}: ${await page.$eval('h1', (h) => h.textContent.trim())}`)

// 2. The verification email (Mailpit), its link, then the password.
let link
for (let i = 0; i < 30 && !link; i++) {
  const found = await (await fetch(`${MAILPIT}/api/v1/search?query=${encodeURIComponent(`to:${email}`)}`)).json()
  const id = found.messages?.[0]?.ID
  if (id) {
    const message = await (await fetch(`${MAILPIT}/api/v1/message/${id}`)).json()
    link = message.Text.match(/https?:\/\/\S+action-token\S+/)?.[0]
  }
  if (!link) await sleep(500)
}
if (!link) throw new Error('no verification email')
await page.goto(link, { waitUntil: 'networkidle0' })
// Keycloak may ask to confirm before using the link.
if (await page.$('a[href*="action-token"]')) await Promise.all([page.waitForNavigation({ waitUntil: 'networkidle0' }), page.click('a[href*="action-token"]')])
await page.waitForSelector('#password-new', { timeout: 15000 })
await snap('02-choose-password')
await page.type('#password-new', password)
await page.type('#password-confirm', password)
await Promise.all([page.waitForNavigation({ waitUntil: 'networkidle0' }), page.click('input[type=submit]')])
log('email confirmed, password chosen')

// 3. Back in the app: the onboarding.
await page.waitForFunction(() => document.body.innerText.includes('One step left'), { timeout: 20000 })
await snap('03-onboarding')
await clickText('button[role=radio]', 'Company, for hiring')
await page.waitForSelector('#organization-name')
await page.type('#organization-name', organization)
await snap('04-onboarding-company')
await clickText('button', 'Create and continue')
await page.waitForFunction(() => /Good (morning|afternoon|evening)/.test(document.body.innerText), { timeout: 20000 })
await sleep(800)
await snap('05-home')
const me = await page.evaluate(() => document.body.innerText)
log(`organization created; the app shows: ${me.includes(organization) ? organization : '(not the organization!)'}, ${me.includes('Owner') ? 'Owner' : '(no owner role)'}`)

// 4. An exam, its free first session, then a second session that must be paid.
const API = process.env.API ?? 'http://localhost:8000'
const token = await page.evaluate(() => {
  const key = Object.keys(sessionStorage).find((k) => k.startsWith('oidc.user:'))
  return JSON.parse(sessionStorage.getItem(key)).access_token
})
async function call(method, p, body) {
  const r = await fetch(API + p, { method, headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })
  const t = await r.text()
  if (r.status >= 300) throw new Error(`${method} ${p} ${r.status} ${t}`)
  return t ? JSON.parse(t) : null
}
const exam = await call('POST', '/api/exams', { title: 'Backend developer test', durationMinutes: 90, securityLevel: 'BROWSER' })
await call('POST', `/api/exams/${exam.id}/items`, { points: 1, content: { type: 'MCQ', prompt: 'Which HTTP status means Created?', multipleAnswers: false,
  options: [{ id: 'a', text: '200', correct: false }, { id: 'b', text: '201', correct: true }, { id: 'c', text: '204', correct: false }] } })
const window = (hours) => ({ startsAt: new Date(Date.now() + 3_600_000).toISOString(), endsAt: new Date(Date.now() + hours * 3_600_000).toISOString() })
const free = await call('POST', `/api/exams/${exam.id}/sessions`, { title: 'First round', ...window(4) })
await call('POST', `/api/sessions/${free.id}/candidates`, { emails: ['ana@candidates.test', 'bilel@candidates.test', 'chiraz@candidates.test'] })
await sleep(1100)
const paid = await call('POST', `/api/exams/${exam.id}/sessions`, { title: 'Second round', ...window(5) })
await call('POST', `/api/sessions/${paid.id}/candidates`, { emails: Array.from({ length: 12 }, (_, i) => `candidate${i + 1}@candidates.test`) })
log(`first session: ${(await call('GET', `/api/sessions/${free.id}/billing`)).status}; second: ${(await call('GET', `/api/sessions/${paid.id}/billing`)).due} TND due`)

await page.goto(`${WEB}/sessions/${free.id}`, { waitUntil: 'networkidle0' })
await page.waitForFunction(() => document.body.innerText.includes('Your first session'), { timeout: 15000 })
await snap('06-session-free')
await page.goto(`${WEB}/sessions/${paid.id}`, { waitUntil: 'networkidle0' })
await page.waitForFunction(() => document.body.innerText.includes('Candidates cannot start until it is paid'), { timeout: 15000 })
await clickText('button', 'Details')
await sleep(300)
await snap('07-session-due')
await clickText('button', 'Pay ')
await page.waitForFunction(() => location.pathname.startsWith('/checkout/'), { timeout: 15000 })
await page.waitForSelector('#card-number')
await snap('08-checkout')

// A declined card, then the card that asks for the bank's code.
async function fillCard(number) {
  for (const sel of ['#card-number', 'input[aria-label="Expiry date"]', 'input[aria-label="Security code"]', '#card-holder']) {
    await page.click(sel)
    await page.keyboard.down('Control')
    await page.keyboard.press('KeyA')
    await page.keyboard.up('Control')
    await page.keyboard.press('Backspace')
  }
  await page.type('#card-number', number)
  await page.type('input[aria-label="Expiry date"]', '1230')
  await page.type('input[aria-label="Security code"]', '123')
  await page.type('#card-holder', 'Sami Trabelsi')
}
await fillCard('4000000000000002')
await clickText('button', 'Pay ')
await page.waitForFunction(() => document.body.innerText.includes('Your card was declined'), { timeout: 15000 })
await snap('09-checkout-declined')
await fillCard('4000002760003184')
await clickText('button', 'Pay ')
await page.waitForSelector('input[aria-label="Code"]', { timeout: 15000 }).catch(async (e) => {
  console.log('fields:', await page.evaluate(() => [...document.querySelectorAll('input')].map((i) => i.value)))
  console.log((await page.evaluate(() => document.body.innerText)).slice(0, 1500))
  throw e
})
await page.type('input[aria-label="Code"]', '123456')
await snap('10-checkout-bank-code')
await clickText('button', 'Confirm')
await page.waitForFunction(() => document.body.innerText.includes('Payment received'), { timeout: 15000 })
await sleep(600)
await snap('11-checkout-paid')
const billing = await call('GET', `/api/sessions/${paid.id}/billing`)
const payment = billing.payments.find((p) => p.status === 'SUCCEEDED')
log(`second session: ${billing.status}, ${payment?.invoiceNumber}, ${payment?.total} TND, ${payment?.card}`)

const invoice = await fetch(`${API}/api/billing/invoices/${payment.id}/pdf`, { headers: { Authorization: `Bearer ${token}` } })
if (out) {
  const { writeFileSync } = await import('node:fs')
  const { execFileSync } = await import('node:child_process')
  writeFileSync(path.join(out, 'invoice.pdf'), Buffer.from(await invoice.arrayBuffer()))
  execFileSync('pdftoppm', ['-png', '-r', '90', '-singlefile', path.join(out, 'invoice.pdf'), path.join(out, '12-invoice')])
}
await page.goto(`${WEB}/billing`, { waitUntil: 'networkidle0' })
await page.waitForFunction(() => document.body.innerText.includes('Pay per session'), { timeout: 15000 })
await snap('13-billing')
let receipt
for (let i = 0; i < 20 && !receipt; i++) {
  receipt = (await (await fetch(`${MAILPIT}/api/v1/search?query=${encodeURIComponent(`to:${email} subject:Receipt`)}`)).json()).messages?.[0]
  if (!receipt) await sleep(500)
}
log(`receipt email: ${receipt ? receipt.Subject : '(none)'}`)
const ok = me.includes(organization) && billing.status === 'PAID' && receipt

await browser.close()

if (process.env.KEEP !== '1') {
  const { execFileSync } = await import('node:child_process')
  const slug = organization.toLowerCase().replace(/[^a-z0-9]+/g, '-')
  const psql = (sql) => execFileSync('docker', ['exec', '-i', 'proctorlab-postgres-1', 'psql', '-U', 'proctorlab', '-d', 'proctorlab', '-At', '-v', 'ON_ERROR_STOP=1', '-c', sql])
  for (const table of ['payments', 'audit_log', 'session_candidates', 'exam_sessions', 'exam_items', 'exams', 'users']) {
    psql(`delete from ${table} where institution_id = '${slug}'`)
  }
  psql(`delete from institutions where id = '${slug}'`)
  const KC = process.env.KC ?? 'http://localhost:8081'
  const admin = (await (await fetch(`${KC}/realms/master/protocol/openid-connect/token`, { method: 'POST', body: new URLSearchParams({ grant_type: 'password', client_id: 'admin-cli', username: 'admin', password: 'admin' }) })).json()).access_token
  const headers = { Authorization: `Bearer ${admin}` }
  for (const user of await (await fetch(`${KC}/admin/realms/proctorlab/users?email=${encodeURIComponent(email)}&exact=true`, { headers })).json()) {
    await fetch(`${KC}/admin/realms/proctorlab/users/${user.id}`, { method: 'DELETE', headers })
  }
  for (const group of await (await fetch(`${KC}/admin/realms/proctorlab/groups?search=${slug}&exact=true`, { headers })).json()) {
    await fetch(`${KC}/admin/realms/proctorlab/groups/${group.id}`, { method: 'DELETE', headers })
  }
  await fetch(`${MAILPIT}/api/v1/search?query=${encodeURIComponent(`to:${email}`)}`, { method: 'DELETE' })
  log(`removed ${organization}, its account and its group`)
}
if (errors.length) console.log('page errors:\n  ' + [...new Set(errors)].join('\n  '))
console.log(ok ? 'OK: signed up, created the organization, ran a free session and paid for the next one' : 'FAILED')
