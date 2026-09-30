import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { app, BrowserWindow, ipcMain, Menu, screen, session, type IpcMainInvokeEvent } from 'electron'
import type { Channel, LaunchState } from '../shared/ipc.js'
import { findLaunchArgument, parseLaunchLink } from '../shared/launch.js'
import { ApiSession, LaunchError } from './api-session.js'
import { collectSystemFacts } from './system-facts.js'

const here = path.dirname(fileURLToPath(import.meta.url))
/** Set by scripts/dev.mjs: the window then loads from Vite's dev server. */
const devServerUrl = process.env.VITE_DEV_SERVER_URL

// Automated tests run without a real camera or microphone, and without the permission prompt.
if (process.env.PROCTORLAB_FAKE_MEDIA === '1') {
  app.commandLine.appendSwitch('use-fake-device-for-media-stream')
  app.commandLine.appendSwitch('use-fake-ui-for-media-stream')
}

const api = new ApiSession()
let window: BrowserWindow | undefined
let launchState: LaunchState = { status: 'waiting' }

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
    },
  })
  window.once('ready-to-show', () => window?.show())
  window.on('closed', () => { window = undefined })

  // The window only ever shows the Secure Client itself: no pop-ups, no navigation away.
  window.webContents.setWindowOpenHandler(() => ({ action: 'deny' }))
  window.webContents.on('will-navigate', (event) => event.preventDefault())

  if (devServerUrl) window.loadURL(devServerUrl)
  else window.loadFile(path.join(here, '../../dist/index.html'))
}

/** IPC is only answered for the Secure Client's own page. */
function fromOwnPage(event: IpcMainInvokeEvent) {
  const url = event.senderFrame?.url ?? ''
  return devServerUrl ? url.startsWith(devServerUrl) : url.startsWith('file://')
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
    // The camera and microphone are the only permissions the page may use.
    session.defaultSession.setPermissionRequestHandler((_webContents, permission, callback) => callback(permission === 'media'))
    session.defaultSession.setPermissionCheckHandler((_webContents, permission) => permission === 'media')

    handle('launch:state', () => launchState)
    handle('api:request', (_event, request) => api.request(request))
    handle('system:facts', () => collectSystemFacts())
    handle('app:quit', () => app.quit())
    screen.on('display-added', () => send('system:displays-changed'))
    screen.on('display-removed', () => send('system:displays-changed'))

    createWindow()
    const link = findLaunchArgument(process.argv)
    if (link) void launch(link)
  })

  app.on('window-all-closed', () => app.quit())
}
