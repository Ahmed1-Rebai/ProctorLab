import { describe, expect, it } from 'vitest'
import clear from './fixtures/webcam-clear.json'
import lowLight from './fixtures/webcam-low-light.json'
import { CameraRules, type CameraEvent } from './rules'

// Detections recorded from the real detectors (see camera.ts, onFrame) on a 31 s test video made
// from CC0 photos (Wikimedia Commons): one face; the same face with a phone held up; an empty desk;
// two people; one face again. Times are milliseconds from the start of the video.
type Recording = { face: [number, number][]; objects: [number, number[]][] }

/** JSON arrays are typed as number[][]: the recordings are pairs. */
const recording = (json: unknown) => json as Recording

const T0 = Date.parse('2026-11-09T09:00:00Z')

/** Plays a recording through the rules, in time order, as the camera loop does. */
function replay({ face, objects }: Recording): { type: string; second: number }[] {
  const rules = new CameraRules()
  const frames = [
    ...face.map(([t, faces]) => ({ t, run: () => rules.face({ at: T0 + t, faces }) })),
    ...objects.map(([t, phones]) => ({ t, run: () => rules.objects({ at: T0 + t, phones }) })),
  ].sort((a, b) => a.t - b.t)
  return frames.flatMap(({ run }) => run()).map((event: CameraEvent) => ({ type: event.type, second: (event.at - T0) / 1000 }))
}

describe.each([
  ['clear image', recording(clear)],
  ['dark, noisy image', recording(lowLight)],
])('recorded webcam session: %s', (_, recording) => {
  const events = replay(recording)

  it('reports each problem once, in order', () => {
    expect(events.map((e) => e.type)).toEqual(['PHONE_DETECTED', 'FACE_MISSING', 'FACE_RETURNED', 'MULTIPLE_FACES'])
  })

  it('reports each problem while it is on camera', () => {
    const at = (type: string) => events.find((e) => e.type === type)!.second
    expect(at('PHONE_DETECTED')).toBeGreaterThan(6)
    expect(at('PHONE_DETECTED')).toBeLessThan(12)
    expect(at('FACE_MISSING')).toBeGreaterThanOrEqual(12 + 3 - 0.5) // 3 s after the desk appears
    expect(at('FACE_MISSING')).toBeLessThan(19)
    expect(at('FACE_RETURNED')).toBeGreaterThan(18.5)
    expect(at('MULTIPLE_FACES')).toBeGreaterThanOrEqual(19 + 0.5)
    expect(at('MULTIPLE_FACES')).toBeLessThan(25)
  })
})

it('the dark recording really is harder: the phone score hovers around the threshold', () => {
  const phoneScene = recording(lowLight).objects.filter(([t]) => t > 6300 && t < 11700).map(([, phones]) => Math.max(0, ...phones))
  expect(phoneScene.some((score) => score < 0.5)).toBe(true)
  expect(phoneScene.some((score) => score >= 0.5)).toBe(true)
})
