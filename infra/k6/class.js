// A full class: 30 candidates start their exam at the same moment. The workspaces were pre-warmed, so a candidate
// who presses Start should have an editor within a few seconds; each then runs the tests on the shared pool.
//
//   k6 run -e HOLD=60 class.js
//
// time_to_ide        from "Start" (the workspace is claimed) to the gateway serving the editor, per candidate
// prewarm_seconds    how long the whole class's workspaces took to be warm (before the exam starts)
// run_wait / run_exec  the tests, 30 at once on the pool: waiting for a slot, then executing
import http from 'k6/http'
import { check, group, sleep } from 'k6'
import { Counter, Gauge, Trend } from 'k6/metrics'
import { RUN, api, login, must, username } from './lib.js'

const CLASS = RUN.classSize
const HOLD = Number(__ENV.HOLD ?? 60)

const timeToIde = new Trend('time_to_ide', true)
const claimToReady = new Trend('claim_to_ready', true)
const tokenToIde = new Trend('token_to_ide', true)
const runWait = new Trend('run_wait', true)
const runExec = new Trend('run_exec', true)
const prewarmSeconds = new Gauge('prewarm_seconds')
const runs = new Counter('runs')

export const options = {
  setupTimeout: '10m',
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  scenarios: {
    class: { executor: 'per-vu-iterations', vus: CLASS, iterations: 1, maxDuration: '15m' },
  },
  thresholds: {
    // Paper 1, section 10: the editor is there within 5 s of Start when the workspace was pre-warmed.
    time_to_ide: ['p(95)<5000'],
    'http_req_failed{name:POST /api/attempts/:id/workspace}': ['rate==0'],
    checks: ['rate==1'],
  },
}

export function setup() {
  const teacher = login('teacher1')
  const started = Date.now()
  const prewarm = must(api(teacher, 'POST', `/api/sessions/${RUN.class_.id}/prewarm`), 'pre-warm')
  console.log(`pre-warm: ${JSON.stringify(prewarm)}`)
  for (;;) {
    const w = must(api(teacher, 'GET', `/api/sessions/${RUN.class_.id}/workspaces`), 'workspaces')
    if (w.warm >= CLASS) break
    if (w.failed > 0) throw new Error(`${w.failed} workspaces failed to start`)
    if (Date.now() - started > 300_000) throw new Error('the workspaces did not warm up')
    sleep(0.5)
  }
  const seconds = (Date.now() - started) / 1000
  prewarmSeconds.add(seconds)
  console.log(`${CLASS} workspaces warm after ${seconds.toFixed(1)} s`)
  return { seconds }
}

export default function () {
  const me = username(__VU - 1)
  const token = login(me)
  const attempt = must(api(token, 'POST', `/api/sessions/${RUN.class_.id}/attempts`, { accessCode: RUN.class_.accessCode }), 'start the attempt')

  // Everyone presses Start together.
  sleep(Math.max(0, 2 - ((Date.now() / 1000) % 2)))
  const start = Date.now()
  must(api(token, 'POST', `/api/attempts/${attempt.id}/workspace`), 'claim the workspace')
  let workspace
  for (let i = 0; i < 600; i++) {
    workspace = must(api(token, 'GET', `/api/attempts/${attempt.id}/workspace`, undefined, 'GET /api/attempts/:id/workspace'), 'workspace')
    if (workspace.status === 'READY') break
    sleep(0.25)
  }
  const ready = Date.now()
  claimToReady.add(ready - start)
  check(workspace, { 'the workspace is ready': (w) => w.status === 'READY' })

  // What the browser does next: a token, then the editor's page through the gateway (the code-server index).
  const opened = must(api(token, 'POST', `/api/attempts/${attempt.id}/workspace/token`), 'workspace token')
  let served
  for (let i = 0; i < 100; i++) {
    served = http.get(`${RUN.api}${opened.path}?token=${opened.token}`, { tags: { name: 'GET the editor' }, redirects: 5 })
    if (served.status === 200) break
    sleep(0.25)
  }
  const end = Date.now()
  check(served, { 'the editor is served': (r) => r.status === 200 && r.body.includes('<html') })
  tokenToIde.add(end - ready)
  timeToIde.add(end - start)

  // The tests of the candidate's project, on the shared pool, all at the same moment.
  sleep(Math.max(0, 2 - ((Date.now() / 1000) % 2)))
  const run = must(api(token, 'POST', `/api/attempts/${attempt.id}/runs`, { kind: 'TEST' }), 'run the tests')
  let details
  for (let i = 0; i < 1200; i++) {
    details = must(api(token, 'GET', `/api/attempts/${attempt.id}/runs/${run.id}`, undefined, 'GET /api/attempts/:id/runs/:id'), 'run')
    if (!['QUEUED', 'RUNNING'].includes(details.run.status)) break
    sleep(0.5)
  }
  const done = details.run
  check(done, { 'the run finished (tests may fail: they are the starter project)': (r) => ['SUCCEEDED', 'FAILED'].includes(r.status) })
  runs.add(1, { status: done.status })
  runWait.add(done.queuedMillis)
  runExec.add(done.runMillis)

  // Keep the workspace open while the machine is measured.
  sleep(HOLD)
}

export function handleSummary(data) {
  const ms = (m, q) => (data.metrics[m]?.values?.[q] ?? NaN).toFixed(0)
  const text = [
    `class of ${CLASS}: pre-warm ${data.metrics.prewarm_seconds ? data.metrics.prewarm_seconds.values.value.toFixed(1) : '?'} s`,
    `time to the editor after Start (claim -> served): median ${ms('time_to_ide', 'med')} ms, p95 ${ms('time_to_ide', 'p(95)')} ms, max ${ms('time_to_ide', 'max')} ms`,
    `  claim -> ready: median ${ms('claim_to_ready', 'med')} ms; token -> editor served: median ${ms('token_to_ide', 'med')} ms`,
    `tests on the pool, ${CLASS} at once: wait for a slot median ${ms('run_wait', 'med')} ms / p95 ${ms('run_wait', 'p(95)')} ms; execution median ${ms('run_exec', 'med')} ms / p95 ${ms('run_exec', 'p(95)')} ms`,
    '',
  ].join('\n')
  return { stdout: text + '\n', 'results/class.json': JSON.stringify(data, null, 2) }
}
