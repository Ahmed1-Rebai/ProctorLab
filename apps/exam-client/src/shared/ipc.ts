// The bridge between the window and the main process (see preload.cts). The window never sees the
// launch ticket or the client token: API requests go through the main process, which adds the token.

import type { SystemFacts } from './system-check.js'

/** Where the Secure Client is in its launch. */
export type LaunchState =
  | { status: 'waiting' }
  | { status: 'connecting' }
  | { status: 'connected' }
  | { status: 'error'; title: string; message: string }

/** An API request from the window: a path under /api/ on the server the launch link named. */
export type ApiRequest = {
  method: 'GET' | 'POST' | 'PUT' | 'DELETE'
  path: string
  headers: Record<string, string>
  body?: string
}

export type ApiResponse = {
  status: number
  statusText: string
  headers: Record<string, string>
  body: string
}

/** window.proctorlab */
export type SecureClientBridge = {
  launchState(): Promise<LaunchState>
  onLaunchState(listener: (state: LaunchState) => void): () => void
  request(request: ApiRequest): Promise<ApiResponse>
  systemFacts(): Promise<SystemFacts>
  /** Called when a screen is plugged in or removed. */
  onDisplaysChanged(listener: () => void): () => void
  quit(): Promise<void>
}

/** IPC channel names, shared by the main process and the preload script. */
export type Channel = 'launch:state' | 'launch:changed' | 'api:request' | 'system:facts' | 'system:displays-changed' | 'app:quit'
