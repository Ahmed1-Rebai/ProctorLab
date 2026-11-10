// The Secure Client's system check. The rules are pure functions so they can be unit-tested; the
// main process collects the facts (displays, programs, virtual machine) and the window checks
// the camera and microphone. The API applies the same rules again before the exam starts.

/** What the main process finds on the computer. */
export type SystemFacts = {
  clientVersion: string
  os: string
  displays: number
  processNames: string[]
  virtualMachine: boolean
}

/** What the window finds when it opens the camera and microphone. */
export type MediaFacts = {
  camera: boolean
  virtualCamera: boolean
  microphone: boolean
}

/** Sent to the API with the start request (the API's DeviceReport). */
export type DeviceReport = {
  clientVersion: string
  os: string
  displays: number
  blockedApps: string[]
  virtualMachine: boolean
  virtualCamera: boolean
  camera: boolean
  microphone: boolean
}

export type CheckItem = {
  id: 'displays' | 'programs' | 'virtual-machine' | 'camera' | 'microphone'
  label: string
  ok: boolean
  /** What was found, e.g. "2 screens". */
  found: string
  /** What the candidate must do; empty when the check passes. */
  fix: string
}

/** "Discord.exe", "discord", "Discord Helper (Renderer)" → "discord", "discord", "discord helper (renderer)" */
const normalize = (name: string) => name.trim().toLowerCase().replace(/\.(exe|app)$/, '')

/**
 * The blocked programs that are running, by their name in the blocklist. A process matches when its
 * name is the blocked name, starts with it followed by a space or a dot ("zoom.us", "Slack Helper"),
 * or matches a common service/client suffix (e.g. "teamviewer-service", "discord-ptb").
 */
export function findBlockedApps(processNames: readonly string[], blocked: readonly string[]): string[] {
  const running = new Set(processNames.map(normalize))
  return blocked.filter((name) => {
    const target = normalize(name)
    return [...running].some((process) => {
      if (process === target) return true
      if (process.startsWith(`${target} `) || process.startsWith(`${target}.`)) return true
      if (
        process.startsWith(`${target}-service`) ||
        process.startsWith(`${target}_service`) ||
        process.startsWith(`${target}-helper`) ||
        process.startsWith(`${target}_helper`) ||
        process.startsWith(`${target}-ptb`) ||
        process.startsWith(`${target}-canary`)
      ) {
        return true
      }
      return false
    })
  })
}

const VIRTUAL_MODELS = /virtualbox|vmware|kvm|qemu|bochs|parallels|xen|hvm domu|virtual machine|standard pc \(|hyper-v|bhyve|vbox|proxmox/i

/** Hardware model names reported inside common hypervisors. */
export const looksVirtual = (model: string, manufacturer: string) => VIRTUAL_MODELS.test(`${manufacturer} ${model}`)

const VIRTUAL_CAMERAS = /virtual|obs|v4l2 ?loopback|dummy|manycam|xsplit|snap camera|mmhmm|camtwist|splitcam|e2esoft|droidcam|epoccam|nvidia broadcast|camo\b|iriun|altercam|fake/i

/** Cameras that show a video feed instead of the real camera (streaming and phone-camera apps). */
export const isVirtualCamera = (label: string) => VIRTUAL_CAMERAS.test(label)

/**
 * The camera to use: the first real one. Having OBS installed is fine, as long as a real camera is
 * used; when only virtual cameras exist, the check fails.
 */
export function chooseCamera(cameras: readonly { deviceId: string; label: string }[]) {
  const real = cameras.find((camera) => !isVirtualCamera(camera.label))
  return { deviceId: real?.deviceId, onlyVirtual: cameras.length > 0 && !real }
}

export function deviceReport(system: SystemFacts, media: MediaFacts, blocked: readonly string[]): DeviceReport {
  return {
    clientVersion: system.clientVersion,
    os: system.os,
    displays: system.displays,
    blockedApps: findBlockedApps(system.processNames, blocked),
    virtualMachine: system.virtualMachine,
    virtualCamera: media.virtualCamera,
    camera: media.camera,
    microphone: media.microphone,
  }
}

const list = (names: readonly string[]) =>
  names.length <= 1 ? names.join('') : `${names.slice(0, -1).join(', ')} and ${names.at(-1)}`

/** One line per check, with what to fix, in the order the candidate sees them. */
export function checkItems(report: DeviceReport): CheckItem[] {
  const screens = `${report.displays} screen${report.displays === 1 ? '' : 's'}`
  const programs = list([...new Set(report.blockedApps.map(appName))])
  return [
    {
      id: 'displays', label: 'One screen', ok: report.displays === 1, found: screens,
      fix: report.displays === 0
        ? 'No screen was detected. Restart the Secure Client.'
        : 'Disconnect every screen except one (a laptop lid counts too). Mirroring two screens is not allowed either.',
    },
    {
      id: 'programs', label: 'No communication or recording programs',
      ok: report.blockedApps.length === 0,
      found: report.blockedApps.length ? programs : 'None running',
      fix: `Quit ${programs} completely, including from the system tray or the menu bar.`,
    },
    {
      id: 'virtual-machine', label: 'Real computer', ok: !report.virtualMachine,
      found: report.virtualMachine ? 'Virtual machine' : report.os,
      fix: 'Exams cannot run inside a virtual machine. Install the Secure Client on your own computer.',
    },
    {
      id: 'camera', label: 'Camera', ok: report.camera && !report.virtualCamera,
      found: !report.camera ? 'Not available' : report.virtualCamera ? 'Virtual camera only' : 'Working',
      fix: !report.camera
        ? 'Connect a camera, close other programs using it, and allow ProctorLab to use it.'
        : 'Only a virtual camera (such as OBS Virtual Camera) was found. Connect a real camera.',
    },
    {
      id: 'microphone', label: 'Microphone', ok: report.microphone,
      found: report.microphone ? 'Working' : 'Not available',
      fix: 'Connect a microphone and allow ProctorLab to use it.',
    },
  ].map((item) => ({ ...item, fix: item.ok ? '' : item.fix })) as CheckItem[]
}

const APP_NAMES: Record<string, string> = {
  discord: 'Discord', slack: 'Slack', telegram: 'Telegram', whatsapp: 'WhatsApp', signal: 'Signal', skype: 'Skype',
  zoom: 'Zoom', teams: 'Microsoft Teams', 'ms-teams': 'Microsoft Teams', anydesk: 'AnyDesk', teamviewer: 'TeamViewer',
  rustdesk: 'RustDesk', parsec: 'Parsec', 'chrome-remote-desktop-host': 'Chrome Remote Desktop', obs: 'OBS Studio',
  obs64: 'OBS Studio', 'obs-studio': 'OBS Studio', sharex: 'ShareX', bandicam: 'Bandicam', camtasia: 'Camtasia',
  loom: 'Loom', chatgpt: 'ChatGPT', cluely: 'Cluely', remmina: 'Remmina Remote Desktop',
  tigervnc: 'TigerVNC', vncviewer: 'VNC Viewer', tightvnc: 'TightVNC', ultravnc: 'UltraVNC',
}

/** "anydesk" → "AnyDesk" */
export const appName = (name: string) => APP_NAMES[name] ?? name
