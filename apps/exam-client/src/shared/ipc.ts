// The bridge between the window and the main process (see preload.cts). The window never sees the
// launch ticket or the client token: API requests go through the main process, which adds the token.

import type { AccessoryScores } from './accessories.js'
import type { CameraEventType } from './monitoring.js'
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

/** How monitoring is going during the exam, and what the candidate must fix now. */
export type MonitorState = {
  status: 'starting' | 'connected' | 'reconnecting' | 'stopped'
  /** Screens now connected; more than one pauses the exam. */
  displays: number
  /** Blocked programs now running; any pauses the exam. */
  blockedApps: string[]
}

/** A message from the proctor (the API's ProctorMessage). */
export type ProctorMessage = { id: string; attemptId: string; kind: 'MESSAGE' | 'WARNING' | 'TERMINATED'; text: string; sentAt: string }

/** A camera event as the window reports it. */
export type CameraReport = { type: CameraEventType; at: string; data?: Record<string, unknown> }

/** window.proctorlab */
export type SecureClientBridge = {
  launchState(): Promise<LaunchState>
  onLaunchState(listener: (state: LaunchState) => void): () => void
  request(request: ApiRequest): Promise<ApiResponse>
  systemFacts(): Promise<SystemFacts>
  /** Called when a screen is plugged in or removed. */
  onDisplaysChanged(listener: () => void): () => void
  /** Locks the computer down and starts monitoring the attempt. */
  startExam(attemptId: string): Promise<void>
  /** The exam was submitted: sends the last events and releases the computer. */
  finishExam(): Promise<void>
  onMonitorState(listener: (state: MonitorState) => void): () => void
  /** The candidate tried to close the window during the exam. */
  onCloseRefused(listener: () => void): () => void
  /** Something the camera saw, with a JPEG when the event calls for a photo. */
  cameraEvent(event: CameraReport, photo?: Uint8Array): Promise<void>
  /** Scans JPEG images (the whole frame, the head) for headphones, earbuds and phones; the main process runs the detector. */
  scanAccessories(images: Uint8Array[]): Promise<AccessoryScores>
  /** A message from the proctor (each one once). */
  onProctorMessage(listener: (message: ProctorMessage) => void): () => void
  /** Uploads a check-in photo; resolves with its evidence id. */
  uploadCheckInPhoto(purpose: 'SELFIE' | 'ID_CARD', photo: Uint8Array): Promise<string>
  /** Sends the webcam's photo of the candidate to be compared with their phone selfie; resolves with the API's answer. */
  checkDeskFace(photo: Uint8Array): Promise<ApiResponse>
  /**
   * Lets the window show the candidate's workspace (/workspaces/<id>/ with its token, as the API
   * returned them) and nothing else from the network. Resolves with the address of the frame.
   */
  authorizeWorkspace(path: string, token: string): Promise<string>
  /** Closes the Secure Client; refused while an exam is running. */
  quit(): Promise<void>
}

/** IPC channel names, shared by the main process and the preload script. */
export type Channel =
  | 'launch:state' | 'launch:changed' | 'api:request' | 'system:facts' | 'system:displays-changed' | 'app:quit'
  | 'exam:start' | 'exam:finish' | 'exam:close-refused' | 'monitor:state' | 'proctoring:camera' | 'checkin:photo' | 'checkin:desk-face'
  | 'proctor:message' | 'ide:authorize' | 'proctoring:accessories'
