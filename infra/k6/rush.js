// The deadline rush. A session of 300 candidates and a class of 30 with coding workspaces: everybody answers, then everybody
// submits at the same moment (within RUSH seconds), as when a timer runs out. Afterwards, every submission is checked against
// what was sent: none may be lost, and each score must be the one the answers earn.
//
//   k6 run -e RUSH=5 rush.js
//
// submit_duration   how long the submit calls took during the rush
// grade_wait        from the rush to the last coding workspace graded (frozen, archived, hidden tests run on the pool)
import http from 'k6/http'
import { check, fail, sleep } from 'k6'
import exec from 'k6/execution'
import { Counter, Gauge, Trend } from 'k6/metrics'
import { RUN, api, login, must, username } from './lib.js'

const N = RUN.candidates
const CLASS = RUN.classSize
const RUSH = Number(__ENV.RUSH ?? 5)
const START_IN = Number(__ENV.START_IN ?? 60)

const submitDuration = new Trend('submit_duration', true)
const answerDuration = new Trend('answer_duration', true)
const submitted = new Counter('submitted')
const lost = new Gauge('lost_submissions')
const wrongScores = new Gauge('wrong_scores')
const gradeWait = new Gauge('grade_wait_seconds')

export const options = {
  setupTimeout: '10m',
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  teardownTimeout: '15m',
  scenarios: {
    rush: { executor: 'per-vu-iterations', exec: 'rush', vus: N, iterations: 1, maxDuration: '10m' },
    class: { executor: 'per-vu-iterations', exec: 'classRush', vus: CLASS, iterations: 1, maxDuration: '10m' },
  },
  thresholds: {
    submit_duration: ['p(95)<3000'],
    lost_submissions: ['value==0'],
    wrong_scores: ['value==0'],
    checks: ['rate==1'],
  },
}

/** Which option candidate i picks for question q: right when bit (q mod 5) of i is 0. Deterministic, so the score is known. */
const pick = (i, q) => ['a', 'b', 'c', 'd'][(q + ((i >> (q % 5)) & 1)) % 4]
const expectedScore = (i) => RUN.rush.questions.filter((_, q) => pick(i, q) === RUN.rush.questions[q].correct).length

export function setup() {
  const teacher = login('teacher1')
  // The class's workspaces are warm before the exam, as the teacher would have asked.
  must(api(teacher, 'POST', `/api/sessions/${RUN.class_.id}/prewarm`), 'pre-warm')
  const started = Date.now()
  for (;;) {
    const w = must(api(teacher, 'GET', `/api/sessions/${RUN.class_.id}/workspaces`), 'workspaces')
    if (w.warm + w.inUse >= CLASS) break
    if (Date.now() - started > 300_000) fail('the workspaces did not warm up')
    sleep(0.5)
  }
  // Everybody submits at this moment (plus a random part of RUSH seconds).
  return { at: Date.now() + START_IN * 1000 }
}

function waitUntil(ms) {
  const left = ms - Date.now()
  if (left > 0) sleep(left / 1000)
}

export function rush(data) {
  // The virtual users of both scenarios are numbered together: this scenario's own counter gives the candidate.
  const i = exec.scenario.iterationInTest
  const token = login(username(i))
  const attempt = must(api(token, 'POST', `/api/sessions/${RUN.rush.id}/attempts`, { accessCode: RUN.rush.accessCode }), 'start')
  RUN.rush.questions.forEach((question, q) => {
    const res = api(token, 'PUT', `/api/attempts/${attempt.id}/answers/${question.id}`, { selected: [pick(i, q)] }, 'PUT /api/attempts/:id/answers/:id')
    answerDuration.add(res.timings.duration)
    check(res, { 'the answer is saved': (r) => r.status === 204 || r.status === 200 })
  })
  waitUntil(data.at + Math.random() * RUSH * 1000)
  const res = api(token, 'POST', `/api/attempts/${attempt.id}/submit`, undefined, 'POST /api/attempts/:id/submit')
  submitDuration.add(res.timings.duration)
  check(res, { 'the submission is accepted': (r) => r.status === 200 })
  if (res.status === 200) submitted.add(1)
}

export function classRush(data) {
  const i = exec.scenario.iterationInTest
  const token = login(username(i))
  const attempt = must(api(token, 'POST', `/api/sessions/${RUN.class_.id}/attempts`, { accessCode: RUN.class_.accessCode }), 'start')
  must(api(token, 'POST', `/api/attempts/${attempt.id}/workspace`), 'claim the workspace')
  waitUntil(data.at + Math.random() * RUSH * 1000)
  const res = api(token, 'POST', `/api/attempts/${attempt.id}/submit`, undefined, 'POST /api/attempts/:id/submit')
  submitDuration.add(res.timings.duration)
  check(res, { 'the submission is accepted': (r) => r.status === 200 })
  if (res.status === 200) submitted.add(1)
}

/** After the rush: nothing lost, every score right, every coding workspace frozen and graded. */
export function teardown(data) {
  const teacher = login('teacher1')
  const rows = must(api(teacher, 'GET', `/api/sessions/${RUN.rush.id}/results`), 'results')
  const byEmail = new Map(rows.map((r) => [r.email, r]))
  let missing = 0
  let wrong = 0
  for (let i = 0; i < N; i++) {
    const row = byEmail.get(`${username(i)}@proctorlab.test`)
    if (!row || row.status !== 'SUBMITTED') {
      missing++
      continue
    }
    if (Number(row.score) !== expectedScore(i)) wrong++
  }
  const classRows = must(api(teacher, 'GET', `/api/sessions/${RUN.class_.id}/results`), 'class results')
  const classMissing = classRows.filter((r) => r.status !== 'SUBMITTED').length
  lost.add(missing + classMissing)
  wrongScores.add(wrong)
  console.log(`rush session: ${N - missing} of ${N} submitted, ${wrong} wrong scores; class: ${CLASS - classMissing} of ${CLASS} submitted`)

  // The coding work: frozen, archived, graded by the hidden tests on the pool.
  const started = Date.now()
  let book
  for (;;) {
    book = must(api(teacher, 'GET', `/api/sessions/${RUN.class_.id}/gradebook`), 'gradebook')
    if (book.pending === 0 && book.graded >= CLASS) break
    if (Date.now() - started > 600_000) break
    sleep(2)
  }
  const waited = (Date.now() - started) / 1000 + START_IN * 0 // from the end of the rush (the last submissions are within RUSH s of it)
  gradeWait.add(waited)
  console.log(`class gradebook: ${book.graded} graded, ${book.pending} pending, average ${book.average}; ${waited.toFixed(0)} s after the last submission`)
  const w = must(api(teacher, 'GET', `/api/sessions/${RUN.class_.id}/workspaces`), 'workspaces')
  console.log(`class workspaces: ${JSON.stringify({ frozen: w.frozen, inUse: w.inUse, failed: w.failed, used: w.capacity.used })}`)
  if (book.graded < CLASS || w.failed > 0) fail(`not every coding submission was graded: ${book.graded} of ${CLASS}, ${w.failed} workspaces failed`)
}

export function handleSummary(data) {
  const ms = (m, q) => (data.metrics[m]?.values?.[q] ?? NaN).toFixed(0)
  const text = [
    `${N} candidates + ${CLASS} coding workspaces submit within ${RUSH} s:`,
    `submissions accepted: ${data.metrics.submitted?.values.count ?? 0} of ${N + CLASS}`,
    `submit call: median ${ms('submit_duration', 'med')} ms, p95 ${ms('submit_duration', 'p(95)')} ms, max ${ms('submit_duration', 'max')} ms`,
    `answer call: median ${ms('answer_duration', 'med')} ms, p95 ${ms('answer_duration', 'p(95)')} ms`,
    `lost submissions: ${data.metrics.lost_submissions?.values.value}; wrong scores: ${data.metrics.wrong_scores?.values.value}`,
    `coding work graded ${data.metrics.grade_wait_seconds?.values.value?.toFixed(0)} s after the rush`,
    '',
  ].join('\n')
  return { stdout: text + '\n', 'results/rush.json': JSON.stringify(data, null, 2) }
}
