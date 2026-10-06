// Monitoring during the exam. Pure logic, unit-tested: what counts as an event, how events are
// batched and numbered, and which shortcuts are blocked. The main process does the watching.

/** Events the camera reports (see @proctorlab/proctoring). */
export const CAMERA_EVENT_TYPES = [
  'FACE_MISSING', 'FACE_RETURNED', 'MULTIPLE_FACES', 'PHONE_DETECTED', 'HEADPHONES_DETECTED', 'DEVICE_DETECTED', 'GAZE_AWAY', 'CAMERA_UNAVAILABLE',
  'CAMERA_RESTORED',
] as const

export type CameraEventType = (typeof CAMERA_EVENT_TYPES)[number]

export type ClientEventType =
  | 'DISPLAY_ADDED' | 'DISPLAY_REMOVED'
  | 'PROHIBITED_PROCESS' | 'PROHIBITED_PROCESS_CLOSED'
  | 'FOCUS_LOST' | 'FOCUS_RETURNED'
  | 'SHORTCUT_BLOCKED' | 'EXIT_ATTEMPT'
  | CameraEventType

/** An event; evidenceId names a photo already uploaded for it. */
export type ClientEvent = { type: ClientEventType; at: string; data?: Record<string, unknown>; evidenceId?: string }

/** A JPEG starts with FF D8 and ends with FF D9. */
export const isJpeg = (bytes: Uint8Array) =>
  bytes.length > 4 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[bytes.length - 2] === 0xff && bytes[bytes.length - 1] === 0xd9

/** The API accepts photos up to this size. */
export const MAX_PHOTO_BYTES = 1024 * 1024

/** What the API receives (its EventBatch). */
export type EventBatch = { epoch: number; seq: number; sentAt: string; events: ClientEvent[] }

/** What the Secure Client sees on the computer at one moment. */
export type Observation = { displays: number; blockedApps: string[] }

/** The system check passed before the exam started: one screen, nothing blocked. */
export const CHECKED_BEFORE_START: Observation = { displays: 1, blockedApps: [] }

/** The events between two observations: screens plugged in or removed, blocked programs started or closed. */
export function observationEvents(previous: Observation, next: Observation, at: string): ClientEvent[] {
  const events: ClientEvent[] = []
  if (next.displays > previous.displays) {
    events.push({ type: 'DISPLAY_ADDED', at, data: { displays: next.displays, previous: previous.displays } })
  } else if (next.displays < previous.displays) {
    events.push({ type: 'DISPLAY_REMOVED', at, data: { displays: next.displays, previous: previous.displays } })
  }
  const started = next.blockedApps.filter((app) => !previous.blockedApps.includes(app))
  const closed = previous.blockedApps.filter((app) => !next.blockedApps.includes(app))
  if (started.length) events.push({ type: 'PROHIBITED_PROCESS', at, data: { apps: started } })
  if (closed.length) events.push({ type: 'PROHIBITED_PROCESS_CLOSED', at, data: { apps: closed } })
  return events
}

/** The API accepts at most this many events in one batch. */
export const MAX_EVENTS_PER_BATCH = 100

/**
 * Events waiting to be sent. One batch is in flight at a time: until the API acknowledges it, the
 * same batch (same number, same content) is sent again, so a lost answer never loses or duplicates
 * events. Every batch is also a heartbeat, so it may be empty.
 */
export class EventOutbox {
  readonly #epoch: number
  #pending: ClientEvent[] = []
  #inFlight: EventBatch | undefined
  #seq = 0

  constructor(epoch: number) {
    this.#epoch = epoch
  }

  add(event: ClientEvent) {
    this.#pending.push(event)
  }

  /** The batch to send now: the unacknowledged one again, or a new one with the waiting events. */
  next(sentAt: string): EventBatch {
    this.#inFlight ??= { epoch: this.#epoch, seq: ++this.#seq, sentAt, events: this.#pending.splice(0, MAX_EVENTS_PER_BATCH) }
    return this.#inFlight
  }

  acknowledge(seq: number) {
    if (this.#inFlight?.seq === seq) this.#inFlight = undefined
  }

  /** Events not yet acknowledged, in flight or waiting. */
  get unsent() {
    return (this.#inFlight?.events.length ?? 0) + this.#pending.length
  }
}

export type KeyInput = { key: string; control: boolean; meta: boolean; shift: boolean; alt: boolean }

/**
 * The name of a blocked shortcut, or null when the key is allowed: developer tools, reload,
 * closing, printing and saving. Zoom (Ctrl +, -, 0) stays available.
 *
 * While the candidate's editor has the focus ({@code editorFocused}), the keys it needs go through:
 * Ctrl+S saves a file, Ctrl+P opens a file by name, Ctrl+W closes a tab, F5 and Ctrl+R are its own
 * commands. The window has no menu, so they do nothing else; developer tools and closing the
 * application stay blocked.
 */
export function blockedShortcut({ key, control, meta, shift, alt }: KeyInput, editorFocused = false): string | null {
  const k = key.length === 1 ? key.toLowerCase() : key
  const mod = control || meta
  if (k === 'F12' || (mod && shift && ['i', 'j', 'c'].includes(k)) || (meta && alt && ['i', 'j', 'c'].includes(k))) return 'Developer tools'
  if (k === 'PrintScreen') return 'Print Screen'
  if ((mod && k === 'q') || (alt && k === 'F4') || (control && k === 'F4' && !editorFocused)) return 'Close'
  if (editorFocused) return null
  if (k === 'F5' || (mod && k === 'r')) return 'Reload'
  if (mod && k === 'w') return 'Close'
  if (mod && k === 'p') return 'Print'
  if (mod && k === 's') return 'Save'
  return null
}
