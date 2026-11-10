import { describe, expect, it } from 'vitest'
import { checkItems, chooseCamera, deviceReport, findBlockedApps, isVirtualCamera, looksVirtual, type DeviceReport } from './system-check'

const BLOCKED = ['discord', 'zoom', 'teams', 'anydesk', 'obs', 'obs64', 'chatgpt']

describe('findBlockedApps', () => {
  it('matches process names whatever their case or extension', () => {
    expect(findBlockedApps(['Discord.exe', 'explorer.exe', 'AnyDesk'], BLOCKED)).toEqual(['discord', 'anydesk'])
  })

  it('matches helper processes and macOS bundle names', () => {
    expect(findBlockedApps(['Discord Helper (Renderer)', 'zoom.us', 'discord-ptb', 'teamviewer-service'], BLOCKED)).toEqual(['discord', 'zoom', 'teamviewer'].filter(b => BLOCKED.includes(b)))
  })

  it('matches service daemons and canary builds', () => {
    expect(findBlockedApps(['discord-canary', 'anydesk_service'], ['discord', 'anydesk'])).toEqual(['discord', 'anydesk'])
  })

  it('does not match programs that only share the beginning of the name', () => {
    expect(findBlockedApps(['teamsd', 'zoomit', 'obsidian', 'chatgpt-cli-notes'], BLOCKED)).toEqual([])
  })
})

describe('virtual machines and cameras', () => {
  it.each([
    ['VirtualBox', 'innotek GmbH'], ['VMware Virtual Platform', 'VMware, Inc.'], ['Standard PC (Q35 + ICH9, 2009)', 'QEMU'],
    ['Virtual Machine', 'Microsoft Corporation'], ['KVM', 'Red Hat'], ['Hyper-V Virtual Machine', 'Microsoft Corporation'],
    ['Standard PC (i440FX + PIIX, 1996)', 'Proxmox'],
  ])('recognises %s', (model, manufacturer) => {
    expect(looksVirtual(model, manufacturer)).toBe(true)
  })

  it('accepts real hardware', () => {
    expect(looksVirtual('ThinkPad T14 Gen 3', 'LENOVO')).toBe(false)
    expect(looksVirtual('MacBookPro18,1', 'Apple Inc.')).toBe(false)
  })

  it('recognises virtual cameras by their name', () => {
    expect(isVirtualCamera('OBS Virtual Camera')).toBe(true)
    expect(isVirtualCamera('Dummy video device (0x0000)')).toBe(true)
    expect(isVirtualCamera('ManyCam Virtual Webcam')).toBe(true)
    expect(isVirtualCamera('Iriun Webcam')).toBe(true)
    expect(isVirtualCamera('AlterCam Virtual Camera')).toBe(true)
    expect(isVirtualCamera('Integrated Camera (04f2:b6dd)')).toBe(false)
    expect(isVirtualCamera('Logitech BRIO')).toBe(false)
  })

  it('uses a real camera when there is one, even with OBS installed', () => {
    expect(chooseCamera([
      { deviceId: 'obs', label: 'OBS Virtual Camera' },
      { deviceId: 'real', label: 'Integrated Camera' },
    ])).toEqual({ deviceId: 'real', onlyVirtual: false })
    expect(chooseCamera([{ deviceId: 'obs', label: 'OBS Virtual Camera' }])).toEqual({ deviceId: undefined, onlyVirtual: true })
    expect(chooseCamera([])).toEqual({ deviceId: undefined, onlyVirtual: false })
  })
})

describe('checkItems', () => {
  const ready: DeviceReport = deviceReport(
    { clientVersion: '0.1.0', os: 'Linux Mint 22.3 (x64)', displays: 1, processNames: ['bash', 'code'], virtualMachine: false },
    { camera: true, virtualCamera: false, microphone: true },
    BLOCKED,
  )

  it('passes on a ready computer', () => {
    expect(checkItems(ready).every((item) => item.ok && item.fix === '')).toBe(true)
  })

  it('says what to fix', () => {
    const items = checkItems({ ...ready, displays: 2, blockedApps: ['discord', 'obs', 'obs64'], camera: false })
    const byId = Object.fromEntries(items.map((item) => [item.id, item]))
    expect(byId.displays).toMatchObject({ ok: false, found: '2 screens' })
    expect(byId.displays.fix).toContain('Disconnect every screen except one')
    expect(byId.programs).toMatchObject({ ok: false, found: 'Discord and OBS Studio' })
    expect(byId.programs.fix).toBe('Quit Discord and OBS Studio completely, including from the system tray or the menu bar.')
    expect(byId.camera.ok).toBe(false)
    expect(byId['virtual-machine'].ok).toBe(true)
    expect(byId.microphone.ok).toBe(true)
  })

  it('refuses a virtual camera', () => {
    const camera = checkItems({ ...ready, virtualCamera: true }).find((item) => item.id === 'camera')!
    expect(camera).toMatchObject({ ok: false, found: 'Virtual camera only' })
  })
})
