// Runs in the window before the page, with access to Electron's IPC. It exposes a small, fixed API
// as window.proctorlab (see SecureClientBridge); the page itself has no Node.js or Electron access.
import { contextBridge, ipcRenderer, type IpcRendererEvent } from 'electron'
import type { ApiRequest, CameraReport, Channel, LaunchState, MonitorState, ProctorMessage, SecureClientBridge } from '../shared/ipc.js'

const invoke = (channel: Channel, ...args: unknown[]) => ipcRenderer.invoke(channel, ...args)

function subscribe(channel: Channel, listener: (...args: never[]) => void) {
  const wrapped = (_event: IpcRendererEvent, ...args: unknown[]) => listener(...(args as never[]))
  ipcRenderer.on(channel, wrapped)
  return () => { ipcRenderer.removeListener(channel, wrapped) }
}

const bridge: SecureClientBridge = {
  launchState: () => invoke('launch:state'),
  onLaunchState: (listener: (state: LaunchState) => void) => subscribe('launch:changed', listener),
  request: (request: ApiRequest) => invoke('api:request', request),
  systemFacts: () => invoke('system:facts'),
  onDisplaysChanged: (listener: () => void) => subscribe('system:displays-changed', listener),
  startExam: (attemptId: string) => invoke('exam:start', attemptId),
  finishExam: () => invoke('exam:finish'),
  onMonitorState: (listener: (state: MonitorState) => void) => subscribe('monitor:state', listener),
  onCloseRefused: (listener: () => void) => subscribe('exam:close-refused', listener),
  cameraEvent: (event: CameraReport, photo?: Uint8Array) => invoke('proctoring:camera', event, photo),
  scanAccessories: (images: Uint8Array[]) => invoke('proctoring:accessories', images),
  onProctorMessage: (listener: (message: ProctorMessage) => void) => subscribe('proctor:message', listener),
  uploadCheckInPhoto: (purpose: 'SELFIE' | 'ID_CARD', photo: Uint8Array) => invoke('checkin:photo', purpose, photo),
  checkDeskFace: (photo: Uint8Array) => invoke('checkin:desk-face', photo),
  authorizeWorkspace: (path: string, token: string) => invoke('ide:authorize', path, token),
  quit: () => invoke('app:quit'),
}

contextBridge.exposeInMainWorld('proctorlab', bridge)
