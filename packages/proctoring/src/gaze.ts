// Where the candidate looks, measured against their own calibration. Pure logic, unit-tested.

/** Head pose (degrees) and eye direction (MediaPipe blendshapes, -1…1) of one face in one frame. */
export type GazeSample = {
  /** Head turned to the candidate's left (+) or right (-). */
  yaw: number
  /** Head tilted down (+) or up (-). */
  pitch: number
  /** Eyes turned to the candidate's left (+) or right (-). */
  eyeX: number
  /** Eyes turned down (+) or up (-). */
  eyeY: number
}

export const TARGETS = ['CENTER', 'TOP_LEFT', 'TOP_RIGHT', 'BOTTOM_LEFT', 'BOTTOM_RIGHT'] as const
export type Target = (typeof TARGETS)[number]

/** The candidate looking at the centre of the screen and at its four corners (the API's Calibration). */
export type Calibration = { points: (GazeSample & { target: Target })[] }

/**
 * Degrees of gaze per unit of eye blendshape. Measured on portraits whose subject looks at the
 * camera with the head turned: head angle + 24° × eye direction comes out close to 0°.
 */
export const EYE_DEGREES = 24

/** Gaze direction in degrees: x to the candidate's left (+), y down (+). */
export function gazeAngles(sample: GazeSample) {
  return { x: sample.yaw + EYE_DEGREES * sample.eyeX, y: sample.pitch + EYE_DEGREES * sample.eyeY }
}

/** Reads a GazeSample from MediaPipe's blendshapes and 4 × 4 facial transformation matrix (column-major). */
export function gazeSample(blendshapes: Record<string, number>, matrix: ArrayLike<number>): GazeSample {
  const r = (row: number, column: number) => matrix[column * 4 + row]
  const deg = (radians: number) => (radians * 180) / Math.PI
  const b = (name: string) => blendshapes[name] ?? 0
  return {
    yaw: deg(Math.asin(Math.max(-1, Math.min(1, -r(2, 0))))),
    pitch: deg(Math.atan2(r(2, 1), r(2, 2))),
    eyeX: (b('eyeLookOutLeft') + b('eyeLookInRight')) / 2 - (b('eyeLookInLeft') + b('eyeLookOutRight')) / 2,
    eyeY: (b('eyeLookDownLeft') + b('eyeLookDownRight')) / 2 - (b('eyeLookUpLeft') + b('eyeLookUpRight')) / 2,
  }
}

/** The mean of samples taken while looking at one target. */
export function averageSample(samples: GazeSample[]): GazeSample {
  const mean = (key: keyof GazeSample) => samples.reduce((sum, s) => sum + s[key], 0) / samples.length
  return { yaw: mean('yaw'), pitch: mean('pitch'), eyeX: mean('eyeX'), eyeY: mean('eyeY') }
}

export const GAZE_THRESHOLDS = {
  /** The screen is at least this wide and tall around the centre, in degrees (for a small or distant screen). */
  minHalfWidth: 10,
  minHalfHeight: 8,
  /** Looking this far beyond the calibrated screen counts as away (the calibration corners already include a natural spread). */
  margin: 3,
  /** Away for this long: GAZE_AWAY. */
  awayMs: 5000,
  /** When candidate is actively typing, glancing down at the keyboard requires this longer duration before GAZE_AWAY. */
  typingDownwardAwayMs: 9000,
  /** Back on the screen for this long before it can be reported again, and before a look away stops counting. */
  backMs: 1000,
  /** No face for up to this long (the head turned so far that it is lost) does not interrupt a look away. */
  faceGapMs: 2000,
}

export type GazeThresholds = typeof GAZE_THRESHOLDS

/** The part of the gaze field that counts as "on the screen", from the calibration. */
export function screenArea(calibration: Calibration, t: GazeThresholds = GAZE_THRESHOLDS) {
  const angles = calibration.points.map(gazeAngles)
  const centre = gazeAngles(calibration.points.find((p) => p.target === 'CENTER') ?? calibration.points[0])
  const xs = angles.map((a) => a.x)
  const ys = angles.map((a) => a.y)
  return {
    minX: Math.min(...xs, centre.x - t.minHalfWidth) - t.margin,
    maxX: Math.max(...xs, centre.x + t.minHalfWidth) + t.margin,
    minY: Math.min(...ys, centre.y - t.minHalfHeight) - t.margin,
    maxY: Math.max(...ys, centre.y + t.minHalfHeight) + t.margin,
  }
}

/** "down", "left", "down-right"…: where the gaze left the screen area, as the candidate sees it. */
export function offScreen(sample: GazeSample, area: ReturnType<typeof screenArea>): string | null {
  const { x, y } = gazeAngles(sample)
  const vertical = y > area.maxY ? 'down' : y < area.minY ? 'up' : ''
  const horizontal = x > area.maxX ? 'left' : x < area.minX ? 'right' : ''
  return [vertical, horizontal].filter(Boolean).join('-') || null
}

export type GazeEvent = { type: 'GAZE_AWAY'; at: number; data: { direction: string; seconds: number }; photo: boolean }

/** GAZE_AWAY when the candidate looks away from the screen for 5 s, once per look. */
export class GazeRules {
  readonly #area: ReturnType<typeof screenArea>
  readonly #t: GazeThresholds
  #awaySince: number | undefined
  #lastAwayAt = 0
  #backSince: number | undefined
  #reported = false

  constructor(calibration: Calibration, thresholds: Partial<GazeThresholds> = {}) {
    this.#t = { ...GAZE_THRESHOLDS, ...thresholds }
    this.#area = screenArea(calibration, this.#t)
  }

  /** One face frame: the gaze of the candidate's face, or undefined when no face is seen. */
  frame(at: number, sample: GazeSample | undefined, context?: { isTyping?: boolean }): GazeEvent[] {
    // Without a face, FACE_MISSING applies instead; a short gap (the head turned so far that the face is lost)
    // does not interrupt a look away, a long one does.
    if (!sample) {
      if (this.#awaySince !== undefined && at - this.#lastAwayAt > this.#t.faceGapMs) this.#awaySince = undefined
      return []
    }
    const direction = offScreen(sample, this.#area)
    if (!direction) {
      // One frame back on the screen (a noisy detection, a glance at the screen) does not end a look away: it must last.
      this.#backSince ??= at
      if (at - this.#backSince >= this.#t.backMs) {
        this.#awaySince = undefined
        this.#reported = false
        this.#backSince = undefined
      }
      return []
    }
    this.#backSince = undefined
    this.#lastAwayAt = at
    this.#awaySince ??= at

    const threshold = context?.isTyping && direction.startsWith('down') ? this.#t.typingDownwardAwayMs : this.#t.awayMs
    if (this.#reported || at - this.#awaySince < threshold) return []
    this.#reported = true
    return [{ type: 'GAZE_AWAY', at, data: { direction, seconds: Math.round((at - this.#awaySince) / 1000) }, photo: true }]
  }

}
