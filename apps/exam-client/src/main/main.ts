import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { app, BrowserWindow, ipcMain, Menu, screen, session, type IpcMainInvokeEvent } from 'electron'
import type { CameraReport, Channel, LaunchState } from '../shared/ipc.js'
import { IdeAccess } from '../shared/ide-access.js'
import { findLaunchArgument, parseLaunchLink } from '../shared/launch.js'
import { blockedShortcut, CAMERA_EVENT_TYPES, isJpeg, MAX_PHOTO_BYTES } from '../shared/monitoring.js'
import { Accessories } from './accessories.js'
import { ApiSession, LaunchError } from './api-session.js'
import { APP_ORIGIN, registerAppScheme, serveApp } from './app-protocol.js'
import { lockDown, refuseUnsafeSwitches, release } from './lockdown.js'
import { ExamMonitor } from './monitor.js'
import { ProctorChannel } from './proctor-channel.js'
import { collectSystemFacts } from './system-facts.js'

const here = path.dirname(fileURLToPath(import.meta.url))

/** Detects headphones, earbuds and phones the camera detector misses (see accessory-worker.ts); its model ships in models/. */
const accessories = new Accessories(app.isPackaged ? path.join(process.resourcesPath, 'models') : path.join(here, '../../models'))
/** Set by scripts/dev.mjs: the window then loads from Vite's dev server. */
const devServerUrl = process.env.VITE_DEV_SERVER_URL

refuseUnsafeSwitches()
registerAppScheme()

// Automated tests of development builds run without a real camera or microphone, and without the
// permission prompt. Installed builds ignore this: it would let a candidate fake the camera.
if (!app.isPackaged && process.env.PROCTORLAB_FAKE_MEDIA === '1') {
  app.commandLine.appendSwitch('use-fake-device-for-media-stream')
  app.commandLine.appendSwitch('use-fake-ui-for-media-stream')
}

const api = new ApiSession()
/** The one workspace the window may show (the candidate's own VS Code). */
const ide = new IdeAccess()
const monitor = new ExamMonitor(api, (state) => send('monitor:state', state))
const proctor = new ProctorChannel(api, (message) => send('proctor:message', message))
let window: BrowserWindow | undefined
let launchState: LaunchState = { status: 'waiting' }
/** Set when the application is quitting (asked by the system, or after the exam). */
let quitting = false

/** The attempt running in this window, locked down and monitored. */
let examAttempt: string | undefined
const examRunning = () => examAttempt !== undefined

function setLaunchState(state: LaunchState) {
  launchState = state
  send('launch:changed', state)
}

function send(channel: Channel, ...args: unknown[]) {
  window?.webContents.send(channel, ...args)
}

/** A proctorlab:// link was opened: exchange its ticket for a client token. */
async function launch(link: string) {
  const parsed = parseLaunchLink(link)
  if (!parsed) {
    setLaunchState({ status: 'error', title: 'This is not an exam link', message: 'Open your exam from the ProctorLab website.' })
    return
  }
  await finishExam()
  setLaunchState({ status: 'connecting' })
  try {
    await api.connect(parsed.api, parsed.ticket)
    setLaunchState({ status: 'connected' })
  } catch (error) {
    const { title, message } = error instanceof LaunchError
      ? error
      : { title: 'The exam could not be opened', message: String(error) }
    setLaunchState({ status: 'error', title, message })
  }
}

async function startExam(attemptId: string) {
  if (!window || examAttempt === attemptId) return // already running (the page may ask twice)
  await finishExam()
  examAttempt = attemptId
  lockDown(window, () => monitor.record('SHORTCUT_BLOCKED', { shortcut: 'Print Screen' }))
  proctor.open(attemptId)
  await monitor.start(attemptId)
}

async function finishExam() {
  if (!examRunning()) return
  examAttempt = undefined
  ide.clear()
  release(window)
  await Promise.all([monitor.stop(), proctor.close()])
}

function createWindow() {
  window = new BrowserWindow({
    width: 1180,
    height: 820,
    minWidth: 900,
    minHeight: 640,
    title: 'ProctorLab Secure Client',
    backgroundColor: '#0b1530',
    show: false,
    webPreferences: {
      preload: path.join(here, '../preload/preload.cjs'),
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
      spellcheck: false,
      // No developer tools, whatever the keyboard or a menu would say.
      devTools: false,
    },
  })
  window.once('ready-to-show', () => window?.show())
  window.on('closed', () => { window = undefined })

  // The window only ever shows the Secure Client itself: no pop-ups, no navigation away.
  window.webContents.setWindowOpenHandler(() => ({ action: 'deny' }))
  window.webContents.on('will-navigate', (event) => event.preventDefault())

  // Developer tools, reload, close, print and save shortcuts never reach the page.
  window.webContents.on('before-input-event', (event, input) => {
    if (input.type !== 'keyDown') return
    // The candidate's editor is the only frame in the window: when it has the focus it gets the keys it needs.
    const focused = window?.webContents.focusedFrame
    const editorFocused = !!focused && focused !== window?.webContents.mainFrame
    const shortcut = blockedShortcut(input, editorFocused)
    if (!shortcut) return
    event.preventDefault()
    if (examRunning()) monitor.record('SHORTCUT_BLOCKED', { shortcut })
  })
  // During the exam the window cannot be closed; the attempt is recorded. A quit requested by the
  // system (logout, shutdown, a signal) still goes through: the server then notices the silence.
  window.on('close', (event) => {
    if (!examRunning() || quitting) return
    event.preventDefault()
    monitor.record('EXIT_ATTEMPT')
    send('exam:close-refused')
  })
  window.on('blur', () => { if (examRunning()) monitor.record('FOCUS_LOST') })
  window.on('focus', () => { if (examRunning()) monitor.record('FOCUS_RETURNED') })

  window.loadURL(devServerUrl ?? `${APP_ORIGIN}/index.html`)
}

const sameOrigin = (a: string, b: string) => new URL(a).origin === new URL(b).origin

/** IPC is only answered for the Secure Client's own page. */
function fromOwnPage(event: IpcMainInvokeEvent) {
  const url = event.senderFrame?.url ?? ''
  return url.startsWith(devServerUrl ?? `${APP_ORIGIN}/`)
}

function handle(channel: Channel, listener: (event: IpcMainInvokeEvent, ...args: never[]) => unknown) {
  ipcMain.handle(channel, (event, ...args) => {
    if (!fromOwnPage(event)) throw new Error('Refused: not the Secure Client page.')
    return listener(event, ...(args as never[]))
  })
}

// One Secure Client at a time: a link opened while it runs is handed to the running one.
if (!app.requestSingleInstanceLock()) {
  app.quit()
} else {
  app.on('second-instance', (_event, argv) => {
    const link = findLaunchArgument(argv)
    if (link) void launch(link)
    if (window?.isMinimized()) window.restore()
    window?.focus()
  })
  // macOS passes links as an event, also for the link that started the app.
  app.on('open-url', (event, link) => {
    event.preventDefault()
    void app.whenReady().then(() => launch(link))
  })

  app.whenReady().then(() => {
    Menu.setApplicationMenu(null)
    serveApp(path.join(here, '../../dist'))
    // The window never talks to the network itself (the main process calls the API). Anything else
    // is cancelled, such as the usage statistics MediaPipe tries to send to Google. The one exception
    // is the candidate's own workspace, shown in a frame: its requests (and its WebSocket) get the
    // workspace token here, in the main process.
    const networkUrls = ['http://*/*', 'https://*/*', 'ws://*/*', 'wss://*/*']
    session.defaultSession.webRequest.onBeforeRequest({ urls: networkUrls },
      (details, callback) => callback({ cancel: !((devServerUrl && sameOrigin(details.url, devServerUrl)) || ide.allows(details.url)) }))
    session.defaultSession.webRequest.onBeforeSendHeaders({ urls: networkUrls }, (details, callback) => {
      const authorization = ide.authorization(details.url)
      callback(authorization ? { requestHeaders: { ...details.requestHeaders, Authorization: authorization } } : {})
    })
    // The camera and microphone are the only permissions, and only for the Secure Client's own page.
    const ownOrigin = (url: string) => url.startsWith(devServerUrl ?? `${APP_ORIGIN}/`)
    session.defaultSession.setPermissionRequestHandler((webContents, permission, callback) =>
      callback(permission === 'media' && ownOrigin(webContents.getURL())))
    session.defaultSession.setPermissionCheckHandler((_webContents, permission, requestingOrigin) =>
      permission === 'media' && ownOrigin(`${requestingOrigin}/`))

    handle('launch:state', () => launchState)
    handle('api:request', (_event, request) => api.request(request))
    handle('system:facts', () => collectSystemFacts())
    handle('exam:start', (_event, attemptId: string) => startExam(attemptId))
    handle('exam:finish', () => finishExam())
    handle('checkin:photo', (_event, purpose: 'SELFIE' | 'ID_CARD', photo: Uint8Array) => {
      if (!examRunning() || (purpose !== 'SELFIE' && purpose !== 'ID_CARD')) throw new Error('No check-in is running.')
      if (!(photo instanceof Uint8Array) || photo.length > MAX_PHOTO_BYTES || !isJpeg(photo)) throw new Error('Not a JPEG photo.')
      return monitor.uploadCheckInPhoto(purpose, photo)
    })
    handle('checkin:desk-face', (_event, photo: Uint8Array) => {
      if (!examRunning()) throw new Error('No check-in is running.')
      if (!(photo instanceof Uint8Array) || photo.length > MAX_PHOTO_BYTES || !isJpeg(photo)) throw new Error('Not a JPEG photo.')
      return monitor.deskFace(photo)
    })
    handle('proctoring:accessories', (_event, images: Uint8Array[]) => {
      if (!Array.isArray(images) || images.length === 0 || images.length > 3 || !images.every((i) => i instanceof Uint8Array && isJpeg(i) && i.length <= MAX_PHOTO_BYTES)) {
        throw new Error('Refused: not JPEG images.')
      }
      return accessories.scan(images)
    })
    handle('proctoring:camera', (_event, report: CameraReport, photo?: Uint8Array) => {
      if (!examRunning() || !CAMERA_EVENT_TYPES.includes(report?.type)) return
      const validPhoto = photo instanceof Uint8Array && photo.length <= MAX_PHOTO_BYTES && isJpeg(photo) ? photo : undefined
      // A malformed time would make the API refuse the whole batch, with the other events in it.
      const at = typeof report.at === 'string' && !Number.isNaN(Date.parse(report.at)) ? report.at : new Date().toISOString()
      return monitor.recordCamera(report.type, at, report.data, validPhoto)
    })
    handle('ide:authorize', (_event, path: string, token: string) => {
      if (!examRunning() || !api.baseUrl || typeof path !== 'string' || typeof token !== 'string') throw new Error('No exam is running.')
      return ide.authorize(api.baseUrl, path, token)
    })
    handle('app:quit', () => {
      if (examRunning()) {
        monitor.record('EXIT_ATTEMPT')
        send('exam:close-refused')
        return
      }
      app.quit()
    })
    screen.on('display-added', () => send('system:displays-changed'))
    screen.on('display-removed', () => send('system:displays-changed'))

    createWindow()
    const link = findLaunchArgument(process.argv)
    if (link) void launch(link)
  })

  app.on('before-quit', () => {
    accessories.close()
    quitting = true
    if (examRunning()) monitor.record('EXIT_ATTEMPT', { reason: 'quit' })
  })
  app.on('window-all-closed', () => app.quit())
}
