// Prepares a load test: candidate accounts in Keycloak, and three sessions with every candidate invited.
//
//   class    a coding exam (the Java environment, hidden tests) for the first CLASS candidates: 30 workspaces
//   rush     a multiple-choice exam for all CANDIDATES: the 300 submissions of a deadline
//   secure   a Secure Client exam for the first CLASS candidates: proctoring events and their latency
//
// Usage: node prepare.mjs <environment id> [candidates=300] [class=30]
// Writes run.json, which the k6 scripts read. Everything is named "k6 ..." and the accounts load001 ..., so
// cleanup.mjs can remove exactly this.
import { readFileSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const [environmentId, candidates = '300', classSize = '30'] = process.argv.slice(2)
if (!environmentId) {
  console.error('usage: node prepare.mjs <environment id> [candidates] [class]')
  process.exit(1)
}
const N = Number(candidates)
const CLASS = Number(classSize)
const API = process.env.API ?? 'http://localhost:8000'
const KC = process.env.KC ?? 'http://localhost:8081'
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
export const username = (i) => `load${String(i + 1).padStart(3, '0')}`

const form = (body) => ({ method: 'POST', body: new URLSearchParams(body) })
const adminToken = async () => (await (await fetch(`${KC}/realms/master/protocol/openid-connect/token`, form({ grant_type: 'password', client_id: 'admin-cli', username: 'admin', password: 'admin' }))).json()).access_token
const userToken = async (user) => (await (await fetch(`${KC}/realms/proctorlab/protocol/openid-connect/token`, form({ grant_type: 'password', client_id: 'dev-cli', username: user, password: user }))).json()).access_token

// ── Accounts ──
let admin = await adminToken()
const kc = async (method, path, body) => {
  const res = await fetch(`${KC}/admin/realms/proctorlab${path}`, { method, headers: { Authorization: `Bearer ${admin}`, 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })
  if (res.status === 204 || res.status === 201) return { location: res.headers.get('location') }
  return { body: await res.json().catch(() => null), status: res.status }
}
const groupId = (await kc('GET', '/groups?search=demo-university')).body[0].id
const studentRole = (await kc('GET', '/roles/student')).body
let created = 0
const make = async (i) => {
  const name = username(i)
  if ((await kc('GET', `/users?username=${name}&exact=true`)).body.length) return
  const made = await kc('POST', '/users', { username: name, email: `${name}@proctorlab.test`, emailVerified: true, firstName: 'Load', lastName: String(i + 1), enabled: true, credentials: [{ type: 'password', value: name, temporary: false }] })
  const id = made.location.split('/').pop()
  await kc('PUT', `/users/${id}/groups/${groupId}`)
  await kc('POST', `/users/${id}/role-mappings/realm`, [studentRole])
  created++
}
for (let i = 0; i < N; i += 10) await Promise.all(Array.from({ length: Math.min(10, N - i) }, (_, k) => make(i + k)))
console.log(`${N} candidate accounts (${created} created)`)

// ── Exams and sessions ──
const teacher = await userToken('teacher1')
const call = async (method, path, body) => {
  const res = await fetch(API + path, { method, headers: { Authorization: `Bearer ${teacher}`, 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })
  const text = await res.text()
  if (!res.ok) throw new Error(`${method} ${path} -> ${res.status} ${text}`)
  return text ? JSON.parse(text) : null
}
const stamp = new Date().toISOString().slice(5, 16).replace('T', ' ')
const emails = (n) => Array.from({ length: n }, (_, i) => `${username(i)}@proctorlab.test`)
const open = { startsAt: new Date(Date.now() - 60_000).toISOString(), endsAt: new Date(Date.now() + 4 * 3_600_000).toISOString() }
const session = async (exam, size) => {
  const made = await call('POST', `/api/exams/${exam.id}/sessions`, open)
  const { accessCode } = await call('GET', `/api/sessions/${made.id}`)
  await call('POST', `/api/sessions/${made.id}/candidates`, { emails: emails(size) })
  return { id: made.id, accessCode, examId: exam.id }
}

// The questions of the rush: ten with four options, the right one differs from question to question.
const questions = []
const exam = (title, level, minutes) => call('POST', '/api/exams', { title: `k6 ${title} ${stamp}`, durationMinutes: minutes, securityLevel: level })
const rushExam = await exam('rush', 'BROWSER', 120)
for (let q = 0; q < 10; q++) {
  const options = ['a', 'b', 'c', 'd'].map((id, k) => ({ id, text: `Option ${id}`, correct: k === q % 4 }))
  const item = await call('POST', `/api/exams/${rushExam.id}/items`, { points: 1, content: { type: 'MCQ', prompt: `Question ${q + 1}: which option is right?`, multipleAnswers: false, options } })
  questions.push({ id: item.id, correct: options[q % 4].id })
}
const rush = { ...(await session(rushExam, N)), questions }

const classExam = await exam('class', 'BROWSER', 120)
const read = (path) => readFileSync(join(here, '..', '..', 'environments', 'java-maven', 'example', path), 'utf8')
const item = await call('POST', `/api/exams/${classExam.id}/items`, {
  points: 10,
  content: {
    type: 'CODING',
    prompt: 'Complete the Calculator: subtract, multiply, divide, max, min, abs, power and isEven.',
    environmentId,
    hiddenTests: { 'src/test/java/exam/HiddenCalculatorTest.java': read('hidden/src/test/java/exam/HiddenCalculatorTest.java') },
    solution: { 'src/main/java/exam/Calculator.java': read('solution/src/main/java/exam/Calculator.java') },
  },
})
await call('POST', `/api/exams/${classExam.id}/items/${item.id}/reference-check`)
for (let waited = 0; ; waited += 3) {
  const { current, grading } = await call('GET', `/api/exams/${classExam.id}/items/${item.id}/reference-check`)
  if (current && grading?.status === 'GRADED') {
    if (grading.passed !== grading.total) throw new Error(`The reference solution passes ${grading.passed} of ${grading.total} hidden tests`)
    break
  }
  if (grading?.status === 'ERROR') throw new Error('The reference check failed: ' + grading.error)
  if (waited > 180) throw new Error('The reference check did not finish')
  await sleep(3000)
}
const klass = await session(classExam, CLASS)

const secureExam = await exam('secure', 'SECURE_CLIENT', 120)
await call('POST', `/api/exams/${secureExam.id}/items`, { points: 1, content: { type: 'MCQ', prompt: 'One question.', multipleAnswers: false, options: [{ id: 'a', text: 'A', correct: true }, { id: 'b', text: 'B', correct: false }] } })
const secure = await session(secureExam, CLASS)

writeFileSync(join(here, 'run.json'), JSON.stringify({ api: API, keycloak: KC, candidates: N, classSize: CLASS, environmentId, rush, class_: klass, secure }, null, 2))
console.log('sessions ready: class', klass.id, '| rush', rush.id, '| secure', secure.id, '-> run.json')
