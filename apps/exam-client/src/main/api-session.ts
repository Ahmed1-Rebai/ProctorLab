import type { ApiRequest, ApiResponse } from '../shared/ipc.js'

type Problem = { title?: string; detail?: string }

/** A launch that could not be completed, with words for the candidate. */
export class LaunchError extends Error {
  constructor(readonly title: string, message: string) {
    super(message)
  }
}

const TIMEOUT_MS = 15_000

/** Starting monitoring hands out the signing key, and batches must be signed: main process only. */
const MAIN_PROCESS_ONLY = /^\/api\/attempts\/[^/?]+\/(monitoring|events)(\?|$)/

/**
 * The connection to the ProctorLab API. It exchanges the launch ticket for a client token and keeps
 * that token here, in the main process: the window sends its requests through {@link request}.
 */
export class ApiSession {
  #baseUrl: string | undefined
  #token: string | undefined

  async connect(baseUrl: string, ticket: string): Promise<void> {
    this.#baseUrl = undefined
    this.#token = undefined
    let response: Response
    try {
      response = await fetch(`${baseUrl}/api/client/tokens`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify({ ticket }),
        signal: AbortSignal.timeout(TIMEOUT_MS),
      })
    } catch {
      throw new LaunchError('ProctorLab cannot be reached', `Check your internet connection. The Secure Client could not reach ${baseUrl}.`)
    }
    if (response.status === 401) {
      throw new LaunchError('This link has expired',
        'Each link works once, for one minute. Go back to the ProctorLab website and click “Open in Secure Client” again.')
    }
    if (!response.ok) {
      const problem = (await response.json().catch(() => ({}))) as Problem
      throw new LaunchError(problem.title ?? 'The exam could not be opened', problem.detail ?? `The server answered ${response.status}.`)
    }
    const { token } = (await response.json()) as { token: string }
    this.#baseUrl = baseUrl
    this.#token = token
  }

  async request({ method, path, headers, body }: ApiRequest): Promise<ApiResponse> {
    if (!this.#baseUrl || !this.#token) {
      return problem(401, 'Not connected', 'Open the exam from the ProctorLab website.')
    }
    // Only API paths on the server the launch link named: the token is never sent anywhere else.
    // Monitoring belongs to the main process alone, which keeps the signing key.
    if (!/^\/api\/[A-Za-z0-9/_\-.~%]*(\?.*)?$/.test(path) || path.includes('..') || MAIN_PROCESS_ONLY.test(path)) {
      return problem(400, 'Invalid request', `The Secure Client does not send requests to ${path}.`)
    }
    return this.#fetch(method, path, headers, body)
  }

  /** For the main process: the server the launch link named, once connected. */
  get baseUrl(): string | undefined {
    return this.#baseUrl
  }

  /** For the main process: where to open a WebSocket on the API (ws:// or wss://), and the token for it. */
  webSocket(path: string): { url: string; token: string } | undefined {
    if (!this.#baseUrl || !this.#token) return undefined
    return { url: this.#baseUrl.replace(/^http/, 'ws') + path, token: this.#token }
  }

  /** For the main process: a request with extra headers (such as a batch signature). */
  async send(method: ApiRequest['method'], path: string, body?: string, extraHeaders: Record<string, string> = {}): Promise<ApiResponse> {
    if (!this.#baseUrl || !this.#token) {
      return problem(401, 'Not connected', 'Open the exam from the ProctorLab website.')
    }
    return this.#fetch(method, path, { accept: 'application/json', ...(body ? { 'content-type': 'application/json' } : {}) }, body, extraHeaders)
  }

  /** For the main process: one JPEG sent as a multipart form (the check-in's photo of the person at the computer). */
  async sendPhoto(path: string, field: string, photo: Uint8Array): Promise<ApiResponse> {
    if (!this.#baseUrl || !this.#token) {
      return problem(401, 'Not connected', 'Open the exam from the ProctorLab website.')
    }
    const form = new FormData()
    form.append(field, new Blob([new Uint8Array(photo)], { type: 'image/jpeg' }), 'photo.jpg')
    return this.#fetch('POST', path, { accept: 'application/json' }, form)
  }

  async #fetch(method: ApiRequest['method'], path: string, headers: Record<string, string>, body?: string | FormData,
    extraHeaders: Record<string, string> = {}): Promise<ApiResponse> {
    try {
      const response = await fetch(this.#baseUrl + path, {
        method,
        headers: {
          Accept: headers.accept ?? 'application/json',
          ...(headers['content-type'] ? { 'Content-Type': headers['content-type'] } : {}),
          ...extraHeaders,
          Authorization: `Bearer ${this.#token}`,
        },
        body,
        signal: AbortSignal.timeout(TIMEOUT_MS),
      })
      const contentType = response.headers.get('content-type')
      return {
        status: response.status,
        statusText: response.statusText,
        headers: contentType ? { 'content-type': contentType } : {},
        body: await response.text(),
      }
    } catch {
      return problem(503, 'Connection lost', 'The Secure Client could not reach ProctorLab. Check your internet connection.')
    }
  }
}

function problem(status: number, title: string, detail: string): ApiResponse {
  return {
    status,
    statusText: title,
    headers: { 'content-type': 'application/problem+json' },
    body: JSON.stringify({ status, title, detail }),
  }
}
