import { createApiClient, unwrap, type Schemas } from '@proctorlab/api-client'

export { ApiError } from '@proctorlab/api-client'

export type MobileState = Schemas['MobileState']
export type Progress = Schemas['Progress']
export type CheckView = Schemas['CheckView']
export type CheckKind = CheckView['kind']
export type Issue = Schemas['Issue']
export type Box = Schemas['Box']
export type RoomSide = 'NORTH' | 'EAST' | 'SOUTH' | 'WEST' | 'DESK'
export type DocumentType = 'NATIONAL_ID' | 'PASSPORT' | 'STUDENT_CARD' | 'DRIVING_LICENCE' | 'OTHER'

/** A check counts as done once it passed or went to a proctor; a failed one must be taken again. */
export function isDone(progress: Progress, kind: CheckKind) {
  return progress.checks.some((c) => c.kind === kind && c.status !== 'FAILED')
}

const STORAGE_KEY = 'proctorlab-checkin'

type Stored = { token: string; expiresAt: string }

/** The phone's check-in token: in memory, and in this tab's session storage so that a reload keeps the check-in. */
let current: Stored | undefined = read()

function read(): Stored | undefined {
  try {
    const value = JSON.parse(sessionStorage.getItem(STORAGE_KEY) ?? 'null') as Stored | null
    return value && new Date(value.expiresAt) > new Date() ? value : undefined
  } catch {
    return undefined
  }
}

export function hasToken() {
  return current !== undefined && new Date(current.expiresAt) > new Date()
}

export function forgetToken() {
  current = undefined
  try {
    sessionStorage.removeItem(STORAGE_KEY)
  } catch {
    // Storage blocked: the token only lived in memory.
  }
}

/** The phone's API client: same origin (the web server forwards /api), the check-in token, no sign-in. */
const api = createApiClient({ baseUrl: window.location.origin, accessToken: () => current?.token })

/** Opens the check-in with the QR link's secret or the code typed by the candidate. */
export async function openCheckIn(request: { token: string } | { code: string }) {
  const body = 'token' in request ? { token: request.token, code: null } : { token: null, code: request.code }
  const opened = unwrap(await api.POST('/api/mobile-checkin/sessions', { body }))
  current = opened
  try {
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(opened))
  } catch {
    // Storage blocked: keep it in memory only.
  }
}

export async function fetchState() {
  return unwrap(await api.GET('/api/mobile-checkin/state'))
}

function form(parts: [string, Blob][]) {
  return () => {
    const data = new FormData()
    parts.forEach(([name, blob], i) => data.append(name, blob, `${name}-${i}.jpg`))
    return data
  }
}

/** The live selfie: facing the camera, then the head turned one way and the other. */
export async function sendSelfie(frames: Blob[]) {
  return unwrap(await api.POST('/api/mobile-checkin/selfie', {
    // The generated type describes files as strings; the real values are the photos.
    body: { frames: [] as string[] },
    bodySerializer: form(frames.map((frame) => ['frames', frame] as [string, Blob])),
  }))
}

export async function sendDocument(type: DocumentType, photo: Blob) {
  return unwrap(await api.POST('/api/mobile-checkin/document', {
    params: { query: { type } },
    body: { photo: '' },
    bodySerializer: form([['photo', photo]]),
  }))
}

export async function sendRoom(side: RoomSide, photo: Blob, heading: number | undefined) {
  return unwrap(await api.POST('/api/mobile-checkin/room/{side}', {
    params: { path: { side }, query: heading === undefined ? {} : { heading: Math.round(heading) } },
    body: { photo: '' },
    bodySerializer: form([['photo', photo]]),
  }))
}

export async function finishOnPhone() {
  return unwrap(await api.POST('/api/mobile-checkin/finish'))
}
