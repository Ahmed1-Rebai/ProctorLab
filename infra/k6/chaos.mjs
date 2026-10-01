// A workspace is lost in the middle of an exam: its container is killed, as the kernel's out-of-memory killer or a crash
// would. The platform must bring it back by itself, with the files of the latest autosave (what was written after it is the
// known loss, at most one autosave interval) and the candidate's editor must work again.
//
//   node chaos.mjs        (needs run.json; waits for the first autosave: about 5 minutes)
import { execFileSync } from 'node:child_process'
import { readFileSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const run = JSON.parse(readFileSync(join(here, 'run.json'), 'utf8'))
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const t0 = Date.now()
const log = (...a) => console.log(`[${((Date.now() - t0) / 1000).toFixed(0).padStart(4)} s]`, ...a)
const token = async (u) => (await (await fetch(`${run.keycloak}/realms/proctorlab/protocol/openid-connect/token`, { method: 'POST', body: new URLSearchParams({ grant_type: 'password', client_id: 'dev-cli', username: u, password: u }) })).json()).access_token
const call = async (t, method, path, body) => {
  const res = await fetch(run.api + path, { method, headers: { Authorization: `Bearer ${t}`, 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })
  const text = await res.text()
  if (!res.ok) throw new Error(`${method} ${path} -> ${res.status} ${text.slice(0, 200)}`)
  return text ? JSON.parse(text) : null
}
const inside = (id, command) => execFileSync('docker', ['exec', `ws-${id}`, 'sh', '-c', command]).toString().trim()

const me = await token('load001')
const attempt = await call(me, 'POST', `/api/sessions/${run.class_.id}/attempts`, { accessCode: run.class_.accessCode })
let workspace = await call(me, 'POST', `/api/attempts/${attempt.id}/workspace`)
while (workspace.status !== 'READY') {
  await sleep(500)
  workspace = await call(me, 'GET', `/api/attempts/${attempt.id}/workspace`)
}
const id = workspace.id
log('workspace ready:', id)
inside(id, "mkdir -p /home/coder/workspace/notes && echo 'my work before the crash' > /home/coder/workspace/notes/draft.txt")

log('waiting for the first autosave ...')
while (!workspace.lastSavedAt) {
  await sleep(10_000)
  workspace = await call(me, 'GET', `/api/attempts/${attempt.id}/workspace`)
}
log('autosaved at', workspace.lastSavedAt)
inside(id, "echo 'written after the autosave' > /home/coder/workspace/notes/later.txt")

// The crash.
const killed = Date.now()
execFileSync('docker', ['kill', `ws-${id}`])
log('container killed')
let sawRestart = false
let restartedAfter = null
for (;;) {
  const w = await call(me, 'GET', `/api/attempts/${attempt.id}/workspace`)
  if (w.status === 'PROVISIONING' && !sawRestart) {
    sawRestart = true
    log('the platform noticed: status PROVISIONING again after', ((Date.now() - killed) / 1000).toFixed(1), 's')
  }
  if (w.status === 'READY' && sawRestart) {
    restartedAfter = (Date.now() - killed) / 1000
    break
  }
  if (w.status === 'FAILED') throw new Error('the workspace was given up on: ' + w.error)
  if (Date.now() - killed > 180_000) throw new Error('the workspace did not come back')
  await sleep(300)
}
log(`READY again ${restartedAfter.toFixed(1)} s after the crash; same workspace id: ${workspace.id === id}`)

const draft = inside(id, 'cat /home/coder/workspace/notes/draft.txt')
const later = (() => { try { return inside(id, 'cat /home/coder/workspace/notes/later.txt') } catch { return null } })()
const owner = inside(id, "stat -c '%u' /home/coder/workspace/notes/draft.txt")
const leftover = inside(id, 'ls -A /home/coder/workspace | grep -c proctorlab-restored || true')

// The editor works again through the gateway: the same address, a new token.
const open = await call(me, 'POST', `/api/attempts/${attempt.id}/workspace/token`)
const first = await fetch(`${run.api}${open.path}?token=${encodeURIComponent(open.token)}`, { redirect: 'manual' })
const cookie = first.headers.get('set-cookie')?.split(';')[0]
const page = await fetch(`${run.api}${open.path}`, { headers: { Cookie: cookie ?? '' } })
const html = await page.text()

const result = {
  recoverySeconds: Number(restartedAfter.toFixed(1)),
  sameWorkspace: workspace.id === id,
  autosavedFileRestored: draft === 'my work before the crash',
  fileWrittenAfterTheAutosave: later === null ? 'lost (the known limit: at most one autosave interval)' : 'present',
  restoredFilesOwnedByTheCandidate: owner === '1000',
  restoreMarkerLeftBehind: leftover !== '0',
  editorServedAgain: page.status === 200 && html.includes('<html'),
}
log(JSON.stringify(result, null, 2))
writeFileSync(join(here, 'results', 'chaos.json'), JSON.stringify(result, null, 2))
const ok = result.autosavedFileRestored && result.restoredFilesOwnedByTheCandidate && !result.restoreMarkerLeftBehind && result.editorServedAgain && result.sameWorkspace
if (!ok) {
  console.error('FAILED')
  process.exit(1)
}
