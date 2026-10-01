// Ends a load test cleanly: submits every open attempt of the class session (so its workspaces are frozen and removed,
// and the capacity is free again), and waits until they are and their coding work was graded.
//
//   node finish.mjs
import { readFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const run = JSON.parse(readFileSync(join(dirname(fileURLToPath(import.meta.url)), 'run.json'), 'utf8'))
const token = async (u) => (await (await fetch(`${run.keycloak}/realms/proctorlab/protocol/openid-connect/token`, { method: 'POST', body: new URLSearchParams({ grant_type: 'password', client_id: 'dev-cli', username: u, password: u }) })).json()).access_token
const call = async (t, method, path, body) => {
  const res = await fetch(run.api + path, { method, headers: { Authorization: `Bearer ${t}`, 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })
  const text = await res.text()
  if (!res.ok) throw new Error(`${method} ${path} -> ${res.status} ${text.slice(0, 200)}`)
  return text ? JSON.parse(text) : null
}
const users = Array.from({ length: run.classSize }, (_, i) => `load${String(i + 1).padStart(3, '0')}`)
const tokens = await Promise.all(users.map(token))
const attempts = await Promise.all(tokens.map((t) => call(t, 'POST', `/api/sessions/${run.class_.id}/attempts`, { accessCode: run.class_.accessCode })))
await Promise.all(tokens.map((t, i) => call(t, 'POST', `/api/attempts/${attempts[i].id}/submit`).catch(() => null)))
const teacher = await token('teacher1')
for (let waited = 0; waited < 600; waited += 3) {
  const w = await call(teacher, 'GET', `/api/sessions/${run.class_.id}/workspaces`)
  const book = await call(teacher, 'GET', `/api/sessions/${run.class_.id}/gradebook`)
  if (w.capacity.used === 0 && book.pending === 0) {
    console.log(`all ${run.classSize} attempts submitted, ${w.frozen} workspaces frozen and removed, ${book.graded} graded`)
    process.exit(0)
  }
  await new Promise((r) => setTimeout(r, 3000))
}
console.error('the workspaces were not all frozen and graded after 10 minutes')
process.exit(1)
