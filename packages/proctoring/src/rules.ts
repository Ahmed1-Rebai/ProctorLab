// Turns what the camera sees, frame by frame, into proctoring events. Pure logic: the detectors
// run elsewhere (see camera.ts), and these rules are tested on recorded detection data.

import type { GazeSample } from './gaze'

/** Faces counted in one frame (face landmarker, about 5 frames per second), and the candidate's gaze. */
export type FaceFrame = { at: number; faces: number; gaze?: GazeSample }

/** Scores of the phones found in one frame (object detector, about 1.5 frames per second). */
export type ObjectFrame = { at: number; phones: number[] }

export type CameraEventType = 'FACE_MISSING' | 'FACE_RETURNED' | 'MULTIPLE_FACES' | 'PHONE_DETECTED' | 'HEADPHONES_DETECTED' | 'GAZE_AWAY'

export type CameraEvent = {
  type: CameraEventType
  /** Milliseconds since the epoch, when the rule was met. */
  at: number
  data: Record<string, number | string>
  /** Whether a photo of the current frame should go with it. */
  photo: boolean
}

export const DEFAULT_THRESHOLDS = {
  /** No face for this long: FACE_MISSING. Short absences (a sneeze, looking down at a pen) are ignored. */
  faceMissingMs: 3000,
  /** Several faces for this long: MULTIPLE_FACES (one wrong frame is not enough). */
  multipleFacesMs: 1000,
  /** After MULTIPLE_FACES, one face for this long before it can be reported again. */
  multipleFacesRearmMs: 3000,
  /** A phone counts from this detector score (a phone in a hand, at an angle, often scores 0.35–0.5)… */
  phoneMinScore: 0.35,
  /** …in this many of the last 3 object frames (about 2 s): a phone that is picked up for a moment is still seen. */
  phoneFramesInARow: 2,
  /** While a phone stays visible, it is reported again at most this often… */
  phoneRepeatMs: 30_000,
  /** …and after it has been gone this long, its next appearance is reported at once. */
  phoneGoneMs: 3000,
  /** The open-vocabulary detector (every few seconds): headphones or earbuds from this score (clear ones score 0.3–0.7)… */
  headphonesMinScore: 0.2,
  /** …in this many of its last 3 scans (about 15 s)… */
  headphonesScans: 2,
  /** …and reported again at most this often while they stay. */
  headphonesRepeatMs: 120_000,
  /** The same detector counts as one more phone frame from this score (a phone seen from the back, or in part). */
  phoneOpenVocabularyMinScore: 0.35,
}

export type Thresholds = typeof DEFAULT_THRESHOLDS

export class CameraRules {
  readonly #t: Thresholds
  #missingSince: number | undefined
  #missingReported = false
  #multipleSince: number | undefined
  #multipleMax = 0
  #multipleReported = false
  #singleSince: number | undefined
  #phoneRecent: boolean[] = []
  #phoneBest = 0
  #phoneReportedAt: number | undefined
  #phoneGoneSince: number | undefined
  #headphonesRecent: boolean[] = []
  #headphonesReportedAt: number | undefined

  constructor(thresholds: Partial<Thresholds> = {}) {
    this.#t = { ...DEFAULT_THRESHOLDS, ...thresholds }
  }

  face({ at, faces }: FaceFrame): CameraEvent[] {
    const events: CameraEvent[] = []
    // Nobody in front of the camera.
    if (faces === 0) {
      this.#missingSince ??= at
      if (!this.#missingReported && at - this.#missingSince >= this.#t.faceMissingMs) {
        this.#missingReported = true
        events.push({ type: 'FACE_MISSING', at, data: { since: new Date(this.#missingSince).toISOString() }, photo: true })
      }
    } else {
      if (this.#missingReported) {
        events.push({ type: 'FACE_RETURNED', at, data: { missingSeconds: Math.round((at - this.#missingSince!) / 1000) }, photo: false })
      }
      this.#missingSince = undefined
      this.#missingReported = false
    }
    // More than one person.
    if (faces >= 2) {
      this.#singleSince = undefined
      this.#multipleSince ??= at
      this.#multipleMax = Math.max(this.#multipleMax, faces)
      if (!this.#multipleReported && at - this.#multipleSince >= this.#t.multipleFacesMs) {
        this.#multipleReported = true
        events.push({ type: 'MULTIPLE_FACES', at, data: { faces: this.#multipleMax }, photo: true })
      }
    } else {
      this.#multipleSince = undefined
      this.#multipleMax = 0
      if (this.#multipleReported) {
        this.#singleSince ??= at
        if (at - this.#singleSince >= this.#t.multipleFacesRearmMs) {
          this.#multipleReported = false
          this.#singleSince = undefined
        }
      }
    }
    return events
  }

  objects({ at, phones }: ObjectFrame): CameraEvent[] {
    const best = Math.max(0, ...phones.filter((score) => score >= this.#t.phoneMinScore))
    this.#phoneRecent = [...this.#phoneRecent.slice(-2), best > 0]
    if (best === 0) {
      if (this.#phoneRecent.every((seen) => !seen)) this.#phoneBest = 0
      this.#phoneGoneSince ??= at
      if (at - this.#phoneGoneSince >= this.#t.phoneGoneMs) this.#phoneReportedAt = undefined
      return []
    }
    this.#phoneGoneSince = undefined
    this.#phoneBest = Math.max(this.#phoneBest, best)
    const seen = this.#phoneRecent.filter(Boolean).length
    const due = this.#phoneReportedAt === undefined || at - this.#phoneReportedAt >= this.#t.phoneRepeatMs
    if (seen >= this.#t.phoneFramesInARow && due) {
      this.#phoneReportedAt = at
      const confidence = Math.round(this.#phoneBest * 100) / 100
      return [{ type: 'PHONE_DETECTED', at, data: { confidence }, photo: true }]
    }
    return []
  }

  /** One scan of the open-vocabulary detector: its phone score joins the phone frames, its headphones score is judged here. */
  accessories({ at, phone, headphones }: { at: number; phone: number; headphones: number }): CameraEvent[] {
    // Only a phone it saw counts (as one more frame): that it saw none says nothing about the camera detector's frames.
    const events = phone >= this.#t.phoneOpenVocabularyMinScore ? this.objects({ at, phones: [Math.max(phone, this.#t.phoneMinScore)] }) : []
    this.#headphonesRecent = [...this.#headphonesRecent.slice(-2), headphones >= this.#t.headphonesMinScore]
    if (this.#headphonesRecent.filter(Boolean).length >= this.#t.headphonesScans) {
      const due = this.#headphonesReportedAt === undefined || at - this.#headphonesReportedAt >= this.#t.headphonesRepeatMs
      if (due) {
        this.#headphonesReportedAt = at
        events.push({ type: 'HEADPHONES_DETECTED', at, data: { confidence: Math.round(headphones * 100) / 100 }, photo: true })
      }
    } else if (this.#headphonesRecent.every((seen) => !seen)) {
      // Taken off: the next time they appear is reported at once.
      this.#headphonesReportedAt = undefined
    }
    return events
  }
}
