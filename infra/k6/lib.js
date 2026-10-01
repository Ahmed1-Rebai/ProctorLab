// Shared by the k6 scripts: the run prepared by prepare.mjs, signing in, and calls to the platform's API.
import http from 'k6/http'
import { fail } from 'k6'

export const RUN = JSON.parse(open('./run.json'))

/** load001, load002 ... (the candidate accounts prepare.mjs made). */
export const username = (i) => `load${String(i + 1).padStart(3, '0')}`

const form = (body) => ({ headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, tags: { name: 'keycloak token' }, ...{ body } })

/** A token for this account (the dev-cli client of the realm: password grant, for scripts only). */
export function login(user) {
  const res = http.post(`${RUN.keycloak}/realms/proctorlab/protocol/openid-connect/token`,
    { grant_type: 'password', client_id: 'dev-cli', username: user, password: user }, { tags: { name: 'keycloak token' } })
  if (res.status !== 200) fail(`sign-in of ${user}: ${res.status} ${res.body}`)
  return res.json('access_token')
}

/** One call to the API through the edge gateway; the name groups the requests of one endpoint in the results. */
export function api(token, method, path, body, name, expect = [200, 201, 202, 204]) {
  const res = http.request(method, RUN.api + path, body === undefined ? null : JSON.stringify(body), {
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    tags: { name: name ?? `${method} ${path.replace(/[0-9a-f]{8}-[0-9a-f-]{27}/g, ':id')}` },
    responseCallback: http.expectedStatuses(...expect),
  })
  return res
}

/** The JSON body of a call that must have succeeded, or the iteration fails with a message. */
export function must(res, what) {
  if (res.status < 200 || res.status >= 300) fail(`${what}: ${res.status} ${String(res.body).slice(0, 300)}`)
  return res.body ? res.json() : null
}

export const sleepMs = (ms) => {
  // k6's sleep takes seconds
  return ms / 1000
}
