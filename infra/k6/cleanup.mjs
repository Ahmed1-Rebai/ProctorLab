// Removes what a load test made: the exams, sessions, attempts, workspaces and archives of "k6 ..." exams, and the load001 ...
// accounts. Only for a development machine (it talks to the database container and the object storage directly).
//
//   node cleanup.mjs
import { execFileSync } from 'node:child_process'
import { DeleteObjectsCommand, S3Client } from '@aws-sdk/client-s3'

const KC = process.env.KC ?? 'http://localhost:8081'
const psql = (sql) => execFileSync('docker', ['exec', '-i', process.env.POSTGRES ?? 'proctorlab-postgres-1', 'psql', '-U', 'proctorlab', '-d', 'proctorlab', '-At', '-v', 'ON_ERROR_STOP=1', '-c', sql]).toString().trim()

const exams = "select id from exams where title like 'k6 %'"
const sessions = `select id from exam_sessions where exam_id in (${exams})`
const attempts = `select id from attempts where session_id in (${sessions})`

// The workspace archives, before their rows go.
// (and the evidence photos, the certificates' PDFs and uploaded designs: their rows go with the attempts and exams).
const keys = psql(`select snapshot_key from workspaces where attempt_id in (${attempts}) and snapshot_key is not null
  union all select object_key from evidence where attempt_id in (${attempts})
  union all select pdf_key from certificates where attempt_id in (${attempts})
  union all select background_key from certificate_templates where exam_id in (${exams}) and background_key is not null`).split('\n').filter(Boolean)
if (keys.length) {
  const s3 = new S3Client({ endpoint: process.env.S3 ?? 'http://localhost:9000', region: 'us-east-1', forcePathStyle: true, credentials: { accessKeyId: 'proctorlab', secretAccessKey: 'proctorlab-secret' } })
  for (let i = 0; i < keys.length; i += 500) {
    await s3.send(new DeleteObjectsCommand({ Bucket: 'proctorlab', Delete: { Objects: keys.slice(i, i + 500).map((Key) => ({ Key })) } }))
  }
}
console.log(`workspace archives deleted: ${keys.length}`)

const steps = [
  `delete from gradings where attempt_id in (${attempts}) or exam_id in (${exams})`,
  `delete from workspace_runs where attempt_id in (${attempts})`,
  `delete from workspaces where attempt_id in (${attempts})`,
  `delete from proctor_messages where attempt_id in (${attempts})`,
  `delete from checkins where attempt_id in (${attempts})`,
  `delete from checkin_checks where attempt_id in (${attempts})`,
  `delete from checkin_pairings where attempt_id in (${attempts})`,
  `delete from evidence where attempt_id in (${attempts})`,
  `delete from proctoring_events where attempt_id in (${attempts})`,
  `delete from attempt_monitors where attempt_id in (${attempts})`,
  `delete from answers where attempt_id in (${attempts})`,
  `delete from attempts where id in (${attempts})`,
  `delete from workspace_prewarms where session_id in (${sessions})`,
  `delete from launch_tickets where session_id in (${sessions})`,
  `delete from session_candidates where session_id in (${sessions})`,
  `delete from exam_sessions where id in (${sessions})`,
  `delete from exam_items where exam_id in (${exams})`,
  `delete from exams where id in (${exams})`,
]
for (const sql of steps) psql(sql)
// Workspaces nobody had (pre-warmed and never claimed) are not tied to an attempt.
psql("delete from workspaces where attempt_id is null and status in ('REMOVED', 'FAILED')")
console.log('k6 exams, sessions and attempts deleted')

const admin = (await (await fetch(`${KC}/realms/master/protocol/openid-connect/token`, { method: 'POST', body: new URLSearchParams({ grant_type: 'password', client_id: 'admin-cli', username: 'admin', password: 'admin' }) })).json()).access_token
let removed = 0
for (;;) {
  const found = await (await fetch(`${KC}/admin/realms/proctorlab/users?search=load&max=100`, { headers: { Authorization: `Bearer ${admin}` } })).json()
  const mine = found.filter((u) => /^load\d{3}$/.test(u.username))
  if (!mine.length) break
  await Promise.all(mine.map((u) => fetch(`${KC}/admin/realms/proctorlab/users/${u.id}`, { method: 'DELETE', headers: { Authorization: `Bearer ${admin}` } })))
  removed += mine.length
}
try {
  psql("delete from users where email like 'load%@proctorlab.test'")
}
catch {
  // still referenced by something: the rows are harmless
}
console.log(`accounts deleted: ${removed}`)
