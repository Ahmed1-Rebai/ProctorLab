import { describe, expect, it } from 'vitest'
import { averageSample, gazeAngles, GazeRules, gazeSample, offScreen, screenArea, type Calibration, type GazeSample } from './gaze'

const T0 = Date.parse('2026-11-16T09:00:00Z')
const looking = (yaw: number, pitch: number, eyeX = 0, eyeY = 0): GazeSample => ({ yaw, pitch, eyeX, eyeY })

/** A candidate who turns the head about 12° towards the corners of the screen. */
const calibration: Calibration = {
  points: [
    { target: 'CENTER', ...looking(0, 5) },
    { target: 'TOP_LEFT', ...looking(12, -3) },
    { target: 'TOP_RIGHT', ...looking(-12, -3) },
    { target: 'BOTTOM_LEFT', ...looking(12, 13) },
    { target: 'BOTTOM_RIGHT', ...looking(-12, 13) },
  ],
}

/** Face frames every 200 ms with the same gaze. */
const hold = (rules: GazeRules, sample: GazeSample | undefined, seconds: number, start: number) =>
  Array.from({ length: seconds * 5 }, (_, i) => rules.frame(start + i * 200, sample)).flat()

describe('gazeSample', () => {
  it('reads the head pose from the transformation matrix and the eyes from the blendshapes', () => {
    const tilt = (15 * Math.PI) / 180 // head tilted 15° down: rotation about the x axis
    const matrix = [1, 0, 0, 0, 0, Math.cos(tilt), Math.sin(tilt), 0, 0, -Math.sin(tilt), Math.cos(tilt), 0, 0, 0, 0, 1]
    const sample = gazeSample({ eyeLookDownLeft: 0.6, eyeLookDownRight: 0.4, eyeLookOutLeft: 0.2, eyeLookInRight: 0.2 }, matrix)
    expect(sample.pitch).toBeCloseTo(15)
    expect(sample.yaw).toBeCloseTo(0)
    expect(sample.eyeY).toBeCloseTo(0.5)
    expect(sample.eyeX).toBeCloseTo(0.2)
  })

  it('counts the eyes as well as the head', () => {
    // Measured on a portrait: head turned 19.5° right, eyes turned left, looking at the camera.
    expect(gazeAngles(looking(-19.5, 0.3, 0.8, 0.18)).x).toBeCloseTo(-0.3, 0)
  })
})

describe('screen area', () => {
  it('spans the calibration points, with a margin', () => {
    expect(screenArea(calibration)).toEqual({ minX: -15, maxX: 15, minY: -6, maxY: 16 })
  })

  it('is never smaller than a small screen, even if the candidate did not move', () => {
    const still: Calibration = { points: calibration.points.map((p) => ({ ...p, ...looking(0, 5) })) }
    expect(screenArea(still)).toEqual({ minX: -13, maxX: 13, minY: -6, maxY: 16 })
  })

  it('names where the gaze went', () => {
    const area = screenArea(calibration)
    expect(offScreen(looking(0, 5), area)).toBeNull()
    expect(offScreen(looking(-13, 15), area)).toBeNull() // bottom-right corner of the screen
    expect(offScreen(looking(0, 30), area)).toBe('down')
    expect(offScreen(looking(0, 5, 0, 1), area)).toBe('down') // eyes only
    expect(offScreen(looking(30, 5), area)).toBe('left')
    expect(offScreen(looking(-40, 30), area)).toBe('down-right')
    expect(offScreen(looking(0, -20), area)).toBe('up')
  })

  it('averages samples', () => {
    expect(averageSample([looking(2, 4, 0.1, 0), looking(4, 6, 0.3, 0.2)])).toEqual(looking(3, 5, 0.2, 0.1))
  })
})

describe('GazeRules', () => {
  it('reports looking down for 5 s, once', () => {
    const rules = new GazeRules(calibration)
    const events = [...hold(rules, looking(0, 5), 3, T0), ...hold(rules, looking(0, 35), 8, T0 + 3000)]
    expect(events).toEqual([{ type: 'GAZE_AWAY', at: T0 + 8000, data: { direction: 'down', seconds: 5 }, photo: true }])
  })

  it('ignores glances shorter than 5 s', () => {
    const rules = new GazeRules(calibration)
    const glances = [0, 1, 2].flatMap((i) => [...hold(rules, looking(0, 35), 4, T0 + i * 6000), ...hold(rules, looking(0, 5), 2, T0 + i * 6000 + 4000)])
    expect(glances).toEqual([])
  })

  it('reports a new look away after the candidate looked back at the screen', () => {
    const rules = new GazeRules(calibration)
    const events = [
      ...hold(rules, looking(40, 5), 6, T0),
      ...hold(rules, looking(0, 5), 2, T0 + 6000),
      ...hold(rules, looking(-40, 5), 6, T0 + 8000),
    ]
    expect(events.map((e) => e.data.direction)).toEqual(['left', 'right'])
  })

  it('is not reset by a noisy frame or two back on the screen', () => {
    const rules = new GazeRules(calibration)
    const away = looking(0, 35)
    const events = [...hold(rules, away, 2, T0), ...hold(rules, looking(0, 5), 0.4, T0 + 2000), ...hold(rules, away, 4, T0 + 2400)]
    expect(events).toHaveLength(1)
  })

  it('counts a look away through a short loss of the face', () => {
    const rules = new GazeRules(calibration)
    const events = [...hold(rules, looking(60, 5), 3, T0), ...hold(rules, undefined, 1, T0 + 3000), ...hold(rules, looking(60, 5), 3, T0 + 4000)]
    expect(events).toHaveLength(1)
  })

  it('leaves a missing face to FACE_MISSING', () => {
    const rules = new GazeRules(calibration)
    expect([...hold(rules, looking(0, 35), 3, T0), ...hold(rules, undefined, 3, T0 + 3000), ...hold(rules, looking(0, 35), 3, T0 + 6000)]).toEqual([])
  })

  it('dampens downward gaze when the candidate is actively typing', () => {
    const rules = new GazeRules(calibration)
    const holdTyping = (seconds: number, start: number) =>
      Array.from({ length: seconds * 5 }, (_, i) => rules.frame(start + i * 200, looking(0, 35), { isTyping: true })).flat()

    // 6 seconds of looking down while typing should not trigger (standard threshold is 5s, typing is 9s)
    const duringTyping = holdTyping(6, T0)
    expect(duringTyping).toEqual([])

    // Looking down for 10 seconds while typing triggers with dampening
    const longerTyping = holdTyping(4, T0 + 6000)
    expect(longerTyping).toEqual([{ type: 'GAZE_AWAY', at: T0 + 9000, data: { direction: 'down', seconds: 9 }, photo: true }])
  })
})
