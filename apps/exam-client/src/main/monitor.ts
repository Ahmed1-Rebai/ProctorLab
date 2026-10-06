import { createHmac } from 'node:crypto'
import { screen } from 'electron'
import type { ApiResponse, MonitorState } from '../shared/ipc.js'
import {
  CHECKED_BEFORE_START, EventOutbox, observationEvents,
  type CameraEventType, type ClientEventType, type Observation,
} from '../shared/monitoring.js'
import { findBlockedApps } from '../shared/system-check.js'
import type { ApiSession } from './api-session.js'
import { countDisplays, runningProcessNames } from './system-facts.js'

type MonitoringSession = { epoch: number; key: string; checkSeconds: number; heartbeatSeconds: number }

/** How soon events are sent after they happen (the heartbeat sends the rest). */
const SEND_DELAY_MS = 500
/** Before retrying when monitoring could not start. */
const RETRY_START_MS = 5000

/**
 * Watches the computer during the exam and reports to the API: screens and blocked programs every
 * few seconds (and at once when a screen changes), plus what the window reports (focus, blocked
 * shortcuts, attempts to close). Batches are signed with the key the API gave for this attempt; a
 * batch is sent at least every heartbeat interval, empty if nothing happened.
 */
export class ExamMonitor {
  readonly #api: ApiSession
  readonly #onState: (state: MonitorState) => void
  #attemptId: string | undefined
  #key: Buffer | undefined
  #outbox: EventOutbox | undefined
  #blocked: string[] = []
  #observation: Observation = CHECKED_BEFORE_START
  #timers: NodeJS.Timeout[] = []
  #sendTimer: NodeJS.Timeout | undefined
  #sending: Promise<void> | undefined
  #observing = false
  #state: MonitorState = { status: 'stopped', displays: 1, blockedApps: [] }
  readonly #onDisplaysChanged = () => void this.#observe()

  constructor(api: ApiSession, onState: (state: MonitorState) => void) {
    this.#api = api
    this.#onState = onState
  }

  get running() {
    return this.#state.status !== 'stopped'
  }

  get state() {
    return this.#state
  }

  async start(attemptId: string) {
    await this.stop()
    this.#attemptId = attemptId
    this.#observation = CHECKED_BEFORE_START
    this.#setState({ status: 'starting', displays: countDisplays(), blockedApps: [] })
    const [monitoring, session] = await Promise.all([
      this.#api.send('POST', `/api/attempts/${attemptId}/monitoring`),
      this.#api.send('GET', '/api/client/session'),
    ])
    if (this.#attemptId !== attemptId) return // stopped or restarted meanwhile
    if (monitoring.status === 409 || monitoring.status === 404) {
      this.#setState({ ...this.#state, status: 'stopped' }) // the exam is over
      return
    }
    if (monitoring.status !== 200 || session.status !== 200) {
      this.#setState({ ...this.#state, status: 'reconnecting' })
      this.#timers.push(setTimeout(() => void this.start(attemptId), RETRY_START_MS))
      return
    }
    const { epoch, key, checkSeconds, heartbeatSeconds } = JSON.parse(monitoring.body) as MonitoringSession
    this.#key = Buffer.from(key, 'base64')
    this.#outbox = new EventOutbox(epoch)
    this.#blocked = (JSON.parse(session.body) as { blockedApps: string[] }).blockedApps
    screen.on('display-added', this.#onDisplaysChanged)
    screen.on('display-removed', this.#onDisplaysChanged)
    this.#timers.push(setInterval(() => void this.#observe(), checkSeconds * 1000))
    this.#timers.push(setInterval(() => void this.#send(), heartbeatSeconds * 1000))
    await this.#observe()
    await this.#send()
  }

  /** An event the window reports (focus, blocked shortcut, attempt to close). */
  record(type: ClientEventType, data?: Record<string, unknown>, at = new Date().toISOString(), evidenceId?: string) {
    if (!this.#outbox) return
    this.#outbox.add({ type, at, ...(data ? { data } : {}), ...(evidenceId ? { evidenceId } : {}) })
    this.#sendSoon()
  }

  /**
   * A camera event, with its photo: the photo goes straight to the object storage through a link
   * the API signs for this attempt, then the event names it. If the upload fails, the event is
   * still recorded, without a photo.
   */
  async recordCamera(type: CameraEventType, at: string, data: Record<string, unknown> | undefined, photo?: Uint8Array) {
    const attemptId = this.#attemptId
    if (!this.#outbox || !attemptId) return
    let evidenceId: string | undefined
    if (photo) {
      evidenceId = await this.#uploadPhoto(attemptId, photo, 'EVENT')
      if (!evidenceId) data = { ...data, photo: 'upload failed' }
    }
    this.record(type, data, at, evidenceId)
  }

  /** A check-in photo (selfie or student ID), uploaded like evidence; returns its id. */
  async uploadCheckInPhoto(purpose: 'SELFIE' | 'ID_CARD', photo: Uint8Array): Promise<string> {
    const attemptId = this.#attemptId
    const evidenceId = attemptId && this.#outbox ? await this.#uploadPhoto(attemptId, photo, purpose) : undefined
    if (!evidenceId) throw new Error('The photo could not be uploaded. Check your internet connection and try again.')
    return evidenceId
  }

  /** The webcam's photo of the person at the computer, compared by the API with the selfie taken on the phone. */
  async deskFace(photo: Uint8Array): Promise<ApiResponse> {
    const attemptId = this.#attemptId
    if (!attemptId) throw new Error('No check-in is running.')
    return this.#api.sendPhoto(`/api/attempts/${attemptId}/checkin/desk-face`, 'photo', photo)
  }

  async #uploadPhoto(attemptId: string, photo: Uint8Array, purpose: 'EVENT' | 'SELFIE' | 'ID_CARD'): Promise<string | undefined> {
    const response = await this.#api.send('POST', `/api/attempts/${attemptId}/evidence-uploads`,
      JSON.stringify({ contentType: 'image/jpeg', size: photo.length, purpose }))
    if (response.status !== 201) return undefined
    const { evidenceId, uploadUrl, headers } = JSON.parse(response.body) as { evidenceId: string; uploadUrl: string; headers: Record<string, string> }
    try {
      // Straight to the storage, with the headers that were signed; the API token is not sent there.
      const { 'Content-Length': _length, ...signed } = headers
      const upload = await fetch(uploadUrl, { method: 'PUT', headers: signed, body: photo, signal: AbortSignal.timeout(15_000) })
      return upload.ok ? evidenceId : undefined
    } catch {
      return undefined
    }
  }

  /** Stops watching. (Once the exam is submitted, the API accepts no more batches.) */
  async stop() {
    this.#timers.forEach(clearTimeout)
    this.#timers = []
    clearTimeout(this.#sendTimer)
    screen.off('display-added', this.#onDisplaysChanged)
    screen.off('display-removed', this.#onDisplaysChanged)
    await this.#sending
    this.#attemptId = undefined
    this.#outbox = undefined
    this.#key = undefined
    if (this.#state.status !== 'stopped') this.#setState({ ...this.#state, status: 'stopped' })
  }

  async #observe() {
    if (this.#observing || !this.#outbox) return
    this.#observing = true
    try {
      const next: Observation = {
        displays: countDisplays(),
        blockedApps: findBlockedApps(await runningProcessNames(), this.#blocked),
      }
      if (!this.#outbox) return
      const events = observationEvents(this.#observation, next, new Date().toISOString())
      this.#observation = next
      events.forEach((event) => this.#outbox!.add(event))
      if (events.length) this.#sendSoon()
      if (next.displays !== this.#state.displays || next.blockedApps.join() !== this.#state.blockedApps.join()) {
        this.#setState({ ...this.#state, displays: next.displays, blockedApps: next.blockedApps })
      }
    } finally {
      this.#observing = false
    }
  }

  #sendSoon() {
    clearTimeout(this.#sendTimer)
    this.#sendTimer = setTimeout(() => void this.#send(), SEND_DELAY_MS)
  }

  /** Sends the next batch (one at a time); a batch that got no answer is sent again next time. */
  #send(): Promise<void> {
    if (this.#sending) return this.#sending
    this.#sending = this.#sendNext().finally(() => { this.#sending = undefined })
    return this.#sending
  }

  async #sendNext() {
    const outbox = this.#outbox
    const key = this.#key
    const attemptId = this.#attemptId
    if (!outbox || !key || !attemptId) return
    const batch = outbox.next(new Date().toISOString())
    const body = JSON.stringify(batch)
    const signature = `sha256=${createHmac('sha256', key).update(body).digest('hex')}`
    const response = await this.#api.send('POST', `/api/attempts/${attemptId}/events`, body, { 'X-ProctorLab-Signature': signature })
    if (response.status === 202) {
      outbox.acknowledge(batch.seq)
      if (this.#state.status !== 'connected') this.#setState({ ...this.#state, status: 'connected' })
    } else if (response.status === 409) {
      // Submitted, time is up, or another Secure Client window took over: nothing more to report.
      // (Not awaited: stop() waits for this very send to finish.)
      setImmediate(() => void this.stop())
    } else if (response.status >= 400 && response.status < 500 && response.status !== 401) {
      // Refused for good (e.g. malformed): sending it again would not help.
      outbox.acknowledge(batch.seq)
    } else if (this.#state.status !== 'reconnecting') {
      this.#setState({ ...this.#state, status: 'reconnecting' })
    }
  }

  #setState(state: MonitorState) {
    this.#state = state
    this.#onState(state)
  }
}
