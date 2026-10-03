import { describe, expect, it } from 'vitest'
import { CameraRules, type CameraEvent, type FaceFrame, type ObjectFrame } from './rules'

const T0 = Date.parse('2026-11-09T09:00:00Z')

/** Face frames every 200 ms (5 fps): faces[i] is the face count at T0 + 200·i. */
function faceRun(rules: CameraRules, faces: number[], start = T0): CameraEvent[] {
  return faces.flatMap((count, i) => rules.face({ at: start + i * 200, faces: count } satisfies FaceFrame))
}

/** Object frames every 666 ms (1.5 fps): scores[i] are the phone scores in frame i. */
function objectRun(rules: CameraRules, scores: number[][], start = T0): CameraEvent[] {
  return scores.flatMap((phones, i) => rules.objects({ at: start + i * 666, phones } satisfies ObjectFrame))
}

const repeat = <T>(value: T, times: number) => Array.from({ length: times }, () => value)

describe('faces', () => {
  it('reports nothing while one face is in front of the camera', () => {
    expect(faceRun(new CameraRules(), repeat(1, 100))).toEqual([])
  })

  it('ignores a short absence', () => {
    expect(faceRun(new CameraRules(), [...repeat(1, 5), ...repeat(0, 10), ...repeat(1, 5)])).toEqual([]) // 2 s away
  })

  it('reports a missing face after 3 s, once, and its return', () => {
    const events = faceRun(new CameraRules(), [...repeat(1, 5), ...repeat(0, 40), ...repeat(1, 5)])
    expect(events.map((e) => e.type)).toEqual(['FACE_MISSING', 'FACE_RETURNED'])
    expect(events[0]).toMatchObject({ at: T0 + 20 * 200, photo: true, data: { since: new Date(T0 + 5 * 200).toISOString() } })
    expect(events[1]).toMatchObject({ photo: false, data: { missingSeconds: 8 } })
  })

  it('needs a second face for 1 s before reporting it', () => {
    expect(faceRun(new CameraRules(), [1, 2, 2, 1, 2, 1, 1])).toEqual([]) // flickering detections
    const events = faceRun(new CameraRules(), [1, 2, 2, 3, 2, 2, 2, 2])
    expect(events).toEqual([{ type: 'MULTIPLE_FACES', at: T0 + 6 * 200, data: { faces: 3 }, photo: true }])
  })

  it('reports another person again only after they have been gone for 3 s', () => {
    const rules = new CameraRules()
    const visitTwice = [...repeat(2, 10), ...repeat(1, 5), ...repeat(2, 10)] // gone 1 s: same visit
    expect(faceRun(rules, visitTwice).map((e) => e.type)).toEqual(['MULTIPLE_FACES'])
    const later = [...repeat(1, 20), ...repeat(2, 10)] // gone 4 s: a new visit
    expect(faceRun(rules, later, T0 + 60_000).map((e) => e.type)).toEqual(['MULTIPLE_FACES'])
  })
})

describe('phones', () => {
  it('needs two of three frames above the threshold, and a score of 0.35', () => {
    expect(objectRun(new CameraRules(), [[0.9], [], [], [0.8], [], [], [0.3], [0.2, 0.34]])).toEqual([])
    expect(objectRun(new CameraRules(), [[0.4], [], [0.4]]).map((e) => e.type)).toEqual(['PHONE_DETECTED'])
    const events = objectRun(new CameraRules(), [[], [0.62], [0.74, 0.2]])
    expect(events).toEqual([{ type: 'PHONE_DETECTED', at: T0 + 2 * 666, data: { confidence: 0.74 }, photo: true }])
  })

  it('reports a phone held up for a long time every 30 s, not every frame', () => {
    const events = objectRun(new CameraRules(), repeat([0.8], 100)) // about 66 s
    // The first frame at least 30 s after the one at 666 ms is frame 47 (31 302 ms).
    expect(events.map((e) => e.at - T0)).toEqual([666, 47 * 666, 93 * 666])
  })

  it('reports a phone at once when it comes back after being put away', () => {
    const rules = new CameraRules()
    const events = objectRun(rules, [[0.8], [0.8], ...repeat([], 6), [0.8], [0.8]]) // gone 4 s
    expect(events.map((e) => e.type)).toEqual(['PHONE_DETECTED', 'PHONE_DETECTED'])
  })

  it('accepts other thresholds', () => {
    expect(objectRun(new CameraRules({ phoneMinScore: 0.9 }), [[0.8], [0.8]])).toEqual([])
  })
})
