// The candidate's workspace (VS Code) is shown in a frame, but the window never talks to the
// network: only requests for that one workspace are let through, and the main process gives them
// the workspace token, so the page and the IDE never handle it.

const WORKSPACE_PATH = /^\/workspaces\/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\/$/
/** A JWT: three base64url parts. */
const TOKEN = /^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/

const SCHEMES: Record<string, string> = { 'http:': 'http', 'ws:': 'http', 'https:': 'https', 'wss:': 'https' }

export class IdeAccess {
  #base: URL | undefined
  #prefix: string | undefined
  #token: string | undefined

  /**
   * Allows the workspace at {@code path} (as the API returned it, /workspaces/<id>/) on the server
   * the launch link named. Returns the address of the frame.
   */
  authorize(baseUrl: string, path: string, token: string): string {
    const match = WORKSPACE_PATH.exec(path)
    if (!match || !TOKEN.test(token)) throw new Error('Not a workspace.')
    const base = new URL(baseUrl)
    const root = base.pathname.replace(/\/$/, '')
    this.#base = base
    this.#prefix = `${root}${path}`
    this.#token = token
    return `${base.origin}${root}${path}`
  }

  clear() {
    this.#base = undefined
    this.#prefix = undefined
    this.#token = undefined
  }

  /** Whether the request is for the authorized workspace (HTTP or its WebSocket), on the same server. */
  allows(url: string): boolean {
    if (!this.#base || !this.#prefix) return false
    let target: URL
    try {
      target = new URL(url)
    } catch {
      return false
    }
    // The URL parser has already resolved "..", so this cannot be used to leave the workspace.
    return SCHEMES[target.protocol] === SCHEMES[this.#base.protocol] && target.host === this.#base.host
      && target.pathname.startsWith(this.#prefix)
  }

  /** The Authorization header to add to an allowed request. */
  authorization(url: string): string | undefined {
    return this.#token && this.allows(url) ? `Bearer ${this.#token}` : undefined
  }
}
