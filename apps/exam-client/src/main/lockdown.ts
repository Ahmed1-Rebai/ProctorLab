import { app, clipboard, dialog, globalShortcut, type BrowserWindow } from 'electron'

/**
 * Chromium switches that would let a candidate get around the checks in an installed Secure Client:
 * attach developer tools, feed a fake camera, or run without a visible window.
 */
const FORBIDDEN_SWITCHES = [
  'remote-debugging-port', 'remote-debugging-pipe', 'remote-debugging-address', 'auto-open-devtools-for-tabs',
  'use-fake-device-for-media-stream', 'use-fake-ui-for-media-stream', 'use-file-for-fake-video-capture',
  'use-file-for-fake-audio-capture', 'disable-web-security', 'headless',
]

/** Installed builds refuse to start with those switches. Development builds accept them, for testing. */
export function refuseUnsafeSwitches() {
  if (!app.isPackaged) return
  const found = FORBIDDEN_SWITCHES.filter((name) => app.commandLine.hasSwitch(name))
  // Electron chooses the display platform itself (x11 or wayland); only "headless", without a visible window, is refused.
  if (app.commandLine.getSwitchValue('ozone-platform') === 'headless') found.push('ozone-platform=headless')
  if (found.length) {
    dialog.showErrorBox('ProctorLab Secure Client', `The Secure Client cannot start with these options: ${found.map((f) => `--${f}`).join(', ')}.`)
    app.exit(1)
  }
}

/**
 * During the exam: full screen above every other window, hidden from screen capture (Windows and
 * macOS), clipboard emptied, and Print Screen caught.
 */
export function lockDown(window: BrowserWindow, onPrintScreen: () => void) {
  window.setKiosk(true)
  window.setAlwaysOnTop(true, 'screen-saver')
  window.setContentProtection(true)
  window.setMinimizable(false)
  clipboard.clear()
  // Not available everywhere (e.g. Wayland); the window still blocks it while it has the focus.
  globalShortcut.register('PrintScreen', onPrintScreen)
}

/** After the exam: a normal window again. */
export function release(window: BrowserWindow | undefined) {
  globalShortcut.unregisterAll()
  clipboard.clear()
  if (!window || window.isDestroyed()) return
  window.setKiosk(false)
  window.setAlwaysOnTop(false)
  window.setContentProtection(false)
  window.setMinimizable(true)
}
