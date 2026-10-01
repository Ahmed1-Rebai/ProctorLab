// How fast a proctor sees what happens on a candidate's computer. 30 Secure Clients report events (each batch signed with
// the key of its monitoring epoch, as the real client does), while a proctor's dashboard is subscribed to the session over
// STOMP. The latency is measured from the moment the event happened (its timestamp, set by the client before it sends it)
// to the moment the dashboard receives the alert: the network, the API's checks, the database, and the push.
//
//   k6 run -e DURATION=120 -e EVERY=2 alerts.js
//
// alert_latency   event time -> alert received by the dashboard (Paper 1, section 10: p95 <= 3 s)
import http from 'k6/http'
import { check, fail, sleep } from 'k6'
import crypto from 'k6/crypto'
import encoding from 'k6/encoding'
import { WebSocket } from 'k6/websockets'
import exec from 'k6/execution'
import { Counter, Trend } from 'k6/metrics'
import { RUN, api, login, must, username } from './lib.js'

const CLASS = RUN.classSize
const DURATION = Number(__ENV.DURATION ?? 120)
// One event per candidate every EVERY seconds: far more than a real exam, where most candidates raise none for minutes.
const EVERY = Number(__ENV.EVERY ?? 2)
const SESSION = RUN.secure.id

const alertLatency = new Trend('alert_latency', true)
const alertsReceived = new Counter('alerts_received')
const eventsSent = new Counter('events_sent')

export const options = {
  setupTimeout: '10m',
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  scenarios: {
    // Virtual user 1 is the proctor's dashboard, the others are the candidates.
    class: { executor: 'constant-vus', vus: CLASS + 1, duration: `${DURATION + 8}s` },
  },
  thresholds: {
    alert_latency: ['p(95)<3000'],
    'http_req_failed{name:POST /api/attempts/:id/events}': ['rate==0'],
    checks: ['rate==1'],
  },
}

/** Each candidate starts the Secure Client: a launch ticket, a client token, the attempt, and monitoring (the key to sign with). */
export function setup() {
  const clients = []
  for (let i = 0; i < CLASS; i++) {
    const token = login(username(i))
    const ticket = must(api(token, 'POST', `/api/sessions/${SESSION}/launch-ticket`), 'launch ticket')
    const client = must(http.post(`${RUN.api}/api/client/tokens`, JSON.stringify({ ticket: ticket.ticket }), { headers: { 'Content-Type': 'application/json' }, tags: { name: 'POST /api/client/tokens' } }), 'client token')
    const attempt = must(api(client.token, 'POST', '/api/client/attempts', {
      accessCode: RUN.secure.accessCode,
      systemCheck: { clientVersion: '1.0.0', os: 'linux', displays: 1, blockedApps: [], virtualMachine: false, virtualCamera: false, camera: true, microphone: true },
    }), 'client attempt')
    const monitoring = must(api(client.token, 'POST', `/api/attempts/${attempt.id}/monitoring`), 'start monitoring')
    clients.push({ attemptId: attempt.id, token: client.token, epoch: monitoring.epoch, key: monitoring.key })
  }
  // The candidates report for DURATION seconds from here (after the setup); the dashboard stays a few seconds longer.
  return { clients, proctor: login('teacher1'), until: Date.now() + (DURATION + 3) * 1000 }
}

let seq = 0

let watching = false

export default function (data) {
  const id = exec.vu.idInTest
  if (id === 1) {
    if (!watching) {
      watching = true
      return dashboard(data)
    }
    sleep(1)
    return undefined
  }
  const me = data.clients[id - 2]
  if (!me) fail(`no Secure Client for virtual user ${id}`)
  // The dashboard subscribes first.
  if (seq === 0) sleep(3)
  if (Date.now() > data.until - 3000) {
    sleep(1)
    return undefined
  }
  const now = new Date().toISOString()
  seq += 1
  const body = JSON.stringify({ epoch: me.epoch, seq, sentAt: now, events: [{ type: 'PHONE_DETECTED', at: now, data: { confidence: 0.9 } }] })
  const signature = 'sha256=' + crypto.hmac('sha256', encoding.b64decode(me.key), body, 'hex')
  const res = http.post(`${RUN.api}/api/attempts/${me.attemptId}/events`, body, {
    headers: { Authorization: `Bearer ${me.token}`, 'Content-Type': 'application/json', 'X-ProctorLab-Signature': signature },
    tags: { name: 'POST /api/attempts/:id/events' },
    responseCallback: http.expectedStatuses(202),
  })
  check(res, { 'the batch is accepted': (r) => r.status === 202 })
  eventsSent.add(1)
  sleep(EVERY)
}

export function dashboard(data) {
  const url = RUN.api.replace(/^http/, 'ws') + '/ws'
  const ws = new WebSocket(url)
  ws.onopen = () => {
    ws.send(`CONNECT\naccept-version:1.2\nheart-beat:0,0\nAuthorization:Bearer ${data.proctor}\n\n\u0000`)
  }
  ws.onmessage = (message) => {
    const frame = String(message.data)
    if (frame.startsWith('CONNECTED')) {
      ws.send(`SUBSCRIBE\nid:sub-0\ndestination:/topic/sessions/${SESSION}/monitor\n\n\u0000`)
      return
    }
    if (!frame.startsWith('MESSAGE')) {
      if (frame.startsWith('ERROR')) fail('STOMP error: ' + frame.slice(0, 300))
      return
    }
    const received = Date.now()
    const update = JSON.parse(frame.slice(frame.indexOf('\n\n') + 2).replace(/\u0000$/, ''))
    for (const alert of update.alerts ?? []) {
      alertLatency.add(received - Date.parse(alert.occurredAt))
      alertsReceived.add(1)
    }
  }
  ws.onerror = (e) => fail('WebSocket error: ' + e.error)
  // Subscribed a little before the first event, and until a little after the last.
  setTimeout(() => ws.close(), Math.max(1000, data.until - Date.now() + 1000))
}

export function handleSummary(data) {
  const ms = (m, q) => (data.metrics[m]?.values?.[q] ?? NaN).toFixed(0)
  const text = [
    `${CLASS} Secure Clients, one event every ${EVERY} s each (${data.metrics.events_sent?.values.count ?? 0} events), one dashboard subscribed:`,
    `alerts received: ${data.metrics.alerts_received?.values.count ?? 0}`,
    `alert latency (event -> dashboard): median ${ms('alert_latency', 'med')} ms, p95 ${ms('alert_latency', 'p(95)')} ms, p99 ${ms('alert_latency', 'p(99)')} ms, max ${ms('alert_latency', 'max')} ms`,
    '',
  ].join('\n')
  return { stdout: text + '\n', 'results/alerts.json': JSON.stringify(data, null, 2) }
}
