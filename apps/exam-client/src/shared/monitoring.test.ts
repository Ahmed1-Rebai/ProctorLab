import { describe, expect, it } from 'vitest'
import { blockedShortcut, CHECKED_BEFORE_START, EventOutbox, MAX_EVENTS_PER_BATCH, observationEvents, type KeyInput } from './monitoring'

const AT = '2026-11-02T09:00:00.000Z'

describe('observationEvents', () => {
  it('reports nothing while the computer stays as it was checked', () => {
    expect(observationEvents(CHECKED_BEFORE_START, { displays: 1, blockedApps: [] }, AT)).toEqual([])
  })

  it('reports a screen plugged in, then removed', () => {
    const two = { displays: 2, blockedApps: [] }
    expect(observationEvents(CHECKED_BEFORE_START, two, AT)).toEqual([{ type: 'DISPLAY_ADDED', at: AT, data: { displays: 2, previous: 1 } }])
    expect(observationEvents(two, CHECKED_BEFORE_START, AT)).toEqual([{ type: 'DISPLAY_REMOVED', at: AT, data: { displays: 1, previous: 2 } }])
  })

  it('reports each blocked program once when it starts, and when it is closed', () => {
    const discord = { displays: 1, blockedApps: ['discord'] }
    const both = { displays: 1, blockedApps: ['discord', 'anydesk'] }
    expect(observationEvents(CHECKED_BEFORE_START, discord, AT)).toEqual([{ type: 'PROHIBITED_PROCESS', at: AT, data: { apps: ['discord'] } }])
    expect(observationEvents(discord, both, AT)).toEqual([{ type: 'PROHIBITED_PROCESS', at: AT, data: { apps: ['anydesk'] } }])
    expect(observationEvents(both, both, AT)).toEqual([])
    expect(observationEvents(both, CHECKED_BEFORE_START, AT)).toEqual([{ type: 'PROHIBITED_PROCESS_CLOSED', at: AT, data: { apps: ['discord', 'anydesk'] } }])
  })
})

describe('EventOutbox', () => {
  it('numbers batches from 1 and sends empty ones as heartbeats', () => {
    const outbox = new EventOutbox(3)
    const first = outbox.next(AT)
    expect(first).toEqual({ epoch: 3, seq: 1, sentAt: AT, events: [] })
    outbox.acknowledge(1)
    expect(outbox.next(AT).seq).toBe(2)
  })

  it('sends the same batch again until it is acknowledged', () => {
    const outbox = new EventOutbox(1)
    outbox.add({ type: 'FOCUS_LOST', at: AT })
    const batch = outbox.next(AT)
    outbox.add({ type: 'FOCUS_RETURNED', at: AT })
    expect(outbox.next('2026-11-02T09:00:10.000Z')).toBe(batch) // the answer was lost: same number, same content
    expect(outbox.unsent).toBe(2)
    outbox.acknowledge(batch.seq)
    expect(outbox.next(AT)).toMatchObject({ seq: 2, events: [{ type: 'FOCUS_RETURNED' }] })
  })

  it('ignores an acknowledgement for another batch', () => {
    const outbox = new EventOutbox(1)
    outbox.next(AT)
    outbox.acknowledge(7)
    expect(outbox.next(AT).seq).toBe(1)
  })

  it('splits long bursts into batches the API accepts', () => {
    const outbox = new EventOutbox(1)
    for (let i = 0; i < MAX_EVENTS_PER_BATCH + 5; i++) outbox.add({ type: 'FOCUS_LOST', at: AT })
    expect(outbox.next(AT).events).toHaveLength(MAX_EVENTS_PER_BATCH)
    outbox.acknowledge(1)
    expect(outbox.next(AT).events).toHaveLength(5)
  })
})

describe('blockedShortcut', () => {
  const key = (k: string, mods: Partial<KeyInput> = {}): KeyInput => ({ key: k, control: false, meta: false, shift: false, alt: false, ...mods })

  it.each([
    ['F12', key('F12'), 'Developer tools'],
    ['Ctrl+Shift+I', key('I', { control: true, shift: true }), 'Developer tools'],
    ['Cmd+Alt+I', key('i', { meta: true, alt: true }), 'Developer tools'],
    ['Ctrl+R', key('r', { control: true }), 'Reload'],
    ['F5', key('F5'), 'Reload'],
    ['Ctrl+W', key('w', { control: true }), 'Close'],
    ['Cmd+Q', key('q', { meta: true }), 'Close'],
    ['Alt+F4', key('F4', { alt: true }), 'Close'],
    ['Ctrl+P', key('p', { control: true }), 'Print'],
    ['Print Screen', key('PrintScreen'), 'Print Screen'],
  ])('blocks %s', (_, input, name) => {
    expect(blockedShortcut(input)).toBe(name)
  })

  it.each([
    ['Ctrl+S', key('s', { control: true })],
  ])('blocks %s in the exam window too', (_, input) => {
    expect(blockedShortcut(input)).toBe('Save')
  })

  // The candidate's editor needs these; the window has no menu, so they do nothing else.
  it.each([
    ['Ctrl+S saves', key('s', { control: true })],
    ['Ctrl+P opens a file', key('p', { control: true })],
    ['Ctrl+W closes a tab', key('w', { control: true })],
    ['Ctrl+R', key('r', { control: true })],
    ['F5', key('F5')],
    ['Ctrl+F4 closes a tab', key('F4', { control: true })],
    ['typing', key('a')],
  ])('lets the editor have %s', (_, input) => {
    expect(blockedShortcut(input, true)).toBeNull()
  })

  it.each([
    ['F12', key('F12'), 'Developer tools'],
    ['Ctrl+Shift+I', key('I', { control: true, shift: true }), 'Developer tools'],
    ['Alt+F4', key('F4', { alt: true }), 'Close'],
    ['Cmd+Q', key('q', { meta: true }), 'Close'],
    ['Ctrl+Q', key('q', { control: true }), 'Close'],
    ['Print Screen', key('PrintScreen'), 'Print Screen'],
  ])('still blocks %s while the editor has the focus', (_, input, name) => {
    expect(blockedShortcut(input, true)).toBe(name)
  })

  it.each([
    ['typing', key('a')],
    ['capitals', key('R', { shift: true })],
    ['zoom in', key('=', { control: true })],
    ['zoom out', key('-', { control: true })],
    ['arrows', key('ArrowDown')],
    ['Tab', key('Tab')],
  ])('allows %s', (_, input) => {
    expect(blockedShortcut(input)).toBeNull()
  })
})
