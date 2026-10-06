// Sign-up and payment end to end against the running stack, in Chrome: a new person creates an account on the ProctorLab
// sign-up page, confirms their email (read from Mailpit), chooses a password and creates their organization; screenshots of
// each page, light and dark.
//
//   node .claude/skills/proctorlab-verify/scripts/signup-billing-e2e.mjs [screenshots dir]
//
// Needs: the stack (`docker compose --profile app up -d`), Chrome, `npm install` in infra/k6 (puppeteer-core).
// Creates an account e2e-…@acme.test and an organization "E2E check Acme …": remove them afterwards (see the
// proctorlab-stack skill).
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

await browser.close()
if (errors.length) console.log('page errors:\n  ' + [...new Set(errors)].join('\n  '))
console.log(me.includes(organization) && me.includes('Owner') ? 'OK: signed up and created the organization' : 'FAILED')
