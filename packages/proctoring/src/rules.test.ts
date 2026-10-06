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

describe('accessories (the open-vocabulary detector, every few seconds)', () => {
  const scan = (rules: CameraRules, scans: [number, number][], every = 4000) =>
    scans.flatMap(([phone, headphones], i) => rules.accessories({ at: T0 + i * every, phone, headphones }))

  it('reports headphones seen in two of three scans, then at most every two minutes', () => {
    expect(scan(new CameraRules(), [[0, 0.1], [0, 0.5], [0, 0.1], [0, 0.15]])).toEqual([])
    const events = scan(new CameraRules(), [[0, 0.1], [0, 0.31], [0, 0.45], ...repeat<[number, number]>([0, 0.5], 40)])
    expect(events.map((e) => [e.type, e.at - T0, e.photo])).toEqual([
      ['HEADPHONES_DETECTED', 2 * 4000, true],
      ['HEADPHONES_DETECTED', 32 * 4000, true], // the first scan at least 120 s after the report
    ])
    expect(events[0].data).toEqual({ confidence: 0.45 })
  })

  it('reports headphones again at once when they come back after being taken off', () => {
    const events = scan(new CameraRules(), [[0, 0.5], [0, 0.5], [0, 0], [0, 0], [0, 0], [0, 0.5], [0, 0.5]])
    expect(events).toHaveLength(2)
  })

  it('counts a phone it sees as one more phone frame, next to the camera detector', () => {
    const rules = new CameraRules()
    expect(rules.objects({ at: T0, phones: [0.4] })).toEqual([]) // one frame of the camera detector
    const events = rules.accessories({ at: T0 + 1000, phone: 0.45, headphones: 0 }) // the back of a phone, seen by the other
    expect(events.map((e) => e.type)).toEqual(['PHONE_DETECTED'])
  })

  it('does not let a scan that sees no phone cancel what the camera detector saw', () => {
    const rules = new CameraRules()
    rules.objects({ at: T0, phones: [0.5] })
    expect(rules.accessories({ at: T0 + 500, phone: 0.05, headphones: 0 })).toEqual([])
    expect(rules.objects({ at: T0 + 1000, phones: [0.5] }).map((e) => e.type)).toEqual(['PHONE_DETECTED'])
  })
})

describe('what the camera detector does not know (the open-vocabulary detector alone)', () => {
  const scan = (rules: CameraRules, scans: { phone?: number; remote?: number; tv?: number }[], every = 5000) =>
    scans.flatMap((s, i) => rules.accessories({ at: T0 + i * every, phone: s.phone ?? 0, headphones: 0, remote: s.remote, tv: s.tv }))
  /** Camera frames that see nothing, between the scans (the camera detector does not know the back of a phone). */
  const quiet = (rules: CameraRules, from: number, to: number) => {
    for (let t = from; t < to; t += 666) rules.objects({ at: T0 + t, phones: [] })
  }

  it('reports the back of a phone seen in two of its last three scans, or at once when it is sure', () => {
    expect(scan(new CameraRules(), [{ phone: 0.32 }, { phone: 0.1 }, { phone: 0.33 }]).map((e) => [e.type, e.at - T0])).toEqual([
      ['PHONE_DETECTED', 10_000],
    ])
    expect(scan(new CameraRules(), [{ phone: 0.55 }]).map((e) => e.type)).toEqual(['PHONE_DETECTED'])
    expect(scan(new CameraRules(), [{ phone: 0.25 }, { phone: 0.28 }, { phone: 0.2 }])).toEqual([])
  })

  it('does not report the same phone at every scan while the camera detector sees nothing', () => {
    const rules = new CameraRules()
    const events = []
    for (let i = 0; i < 12; i++) {
      events.push(...rules.accessories({ at: T0 + i * 5000, phone: 0.6, headphones: 0 }))
      quiet(rules, i * 5000 + 100, (i + 1) * 5000)
    }
    expect(events.map((e) => e.at - T0)).toEqual([0, 30_000])
  })

  it('reports a television, a remote or another computer in two of the last three camera frames', () => {
    const rules = new CameraRules()
    const frames = [[{ kind: 'tv' as const, score: 0.6 }], [], [{ kind: 'tv' as const, score: 0.7 }], [{ kind: 'tv' as const, score: 0.7 }]]
    const events = frames.flatMap((devices, i) => rules.objects({ at: T0 + i * 666, phones: [], devices }))
    expect(events.map((e) => [e.type, e.data])).toEqual([['DEVICE_DETECTED', { device: 'tv', confidence: 0.7 }]])
    expect(new CameraRules().objects({ at: T0, phones: [], devices: [{ kind: 'remote', score: 0.3 }] })).toEqual([])
  })

  it('reports a remote or a television the open-vocabulary detector sees in two scans', () => {
    const events = scan(new CameraRules(), [{ remote: 0.42 }, { remote: 0.1 }, { remote: 0.5 }, { remote: 0.5 }])
    expect(events.map((e) => [e.type, e.data])).toEqual([['DEVICE_DETECTED', { device: 'remote', confidence: 0.5 }]])
  })
})
