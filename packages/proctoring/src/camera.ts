import type { Detectors } from './detectors'
import { GazeRules, type Calibration } from './gaze'
import { CameraRules, type CameraEvent, type FaceFrame, type ObjectFrame } from './rules'

export type CameraProctorOptions = {
  video: HTMLVideoElement
  detectors: Detectors
  /** An event, with a JPEG of the frame when the event calls for a photo. */
  onEvent: (event: CameraEvent, photo?: Blob) => void
  /** The camera stopped (or started again) delivering images. */
  onCameraChange?: (available: boolean, at: number) => void
  /** Every detection, e.g. to record test data. */
  onFrame?: (frame: { kind: 'face'; frame: FaceFrame } | { kind: 'objects'; frame: ObjectFrame }) => void
  rules?: CameraRules
  /** The candidate's calibration; without it, gaze is not checked. */
  calibration?: Calibration
  faceIntervalMs?: number
  objectIntervalMs?: number
}

/** A camera that delivers no new image for this long is unavailable. */
const STALLED_MS = 5000
/** Photos are at most this wide (a 640 × 480 JPEG is about 40–80 kB). */
const PHOTO_WIDTH = 640

/**
 * Runs the detectors on the camera image: faces about 5 times a second, phones about 1.5 times,
 * and hands each detection to the rules. Events that call for a photo get a JPEG of that frame.
 */
export class CameraProctor {
  readonly #o: Required<Omit<CameraProctorOptions, 'onCameraChange' | 'onFrame' | 'calibration'>> & Pick<CameraProctorOptions, 'onCameraChange' | 'onFrame'>
  readonly #gaze: GazeRules | undefined
  #timers: ReturnType<typeof setInterval>[] = []
  #lastVideoTime = -1
  #lastNewFrameAt = Date.now()
  #available = true
  #timestamp = 0

  constructor(options: CameraProctorOptions) {
    this.#o = { rules: new CameraRules(), faceIntervalMs: 200, objectIntervalMs: 666, ...options }
    this.#gaze = options.calibration ? new GazeRules(options.calibration) : undefined
  }

  start() {
    this.stop()
    this.#lastNewFrameAt = Date.now()
    this.#timers.push(setInterval(() => this.#face(), this.#o.faceIntervalMs))
    this.#timers.push(setInterval(() => this.#objects(), this.#o.objectIntervalMs))
  }

  stop() {
    this.#timers.forEach(clearInterval)
    this.#timers = []
  }

  /** Whether the video has a new image; tracks whether the camera still delivers. */
  #ready(now: number): boolean {
    const { video } = this.#o
    const fresh = video.readyState >= 2 && video.currentTime !== this.#lastVideoTime
    if (fresh) {
      this.#lastVideoTime = video.currentTime
      this.#lastNewFrameAt = now
      if (!this.#available) this.#setAvailable(true, now)
    } else if (this.#available && now - this.#lastNewFrameAt >= STALLED_MS) {
      this.#setAvailable(false, now)
    }
    return video.readyState >= 2
  }

  #setAvailable(available: boolean, at: number) {
    this.#available = available
    this.#o.onCameraChange?.(available, at)
  }

  /** MediaPipe's video mode needs strictly increasing timestamps across both detectors. */
  #nextTimestamp() {
    this.#timestamp = Math.max(this.#timestamp + 1, performance.now())
    return this.#timestamp
  }

  #face() {
    const at = Date.now()
    if (!this.#ready(at) || !this.#available) return
    const { count, gaze } = this.#o.detectors.faces(this.#o.video, this.#nextTimestamp())
    const frame: FaceFrame = { at, faces: count, gaze }
    this.#o.onFrame?.({ kind: 'face', frame })
    this.#o.rules.face(frame).forEach((event) => void this.#emit(event))
    // One person in front of the camera: where do they look?
    this.#gaze?.frame(at, count === 1 ? gaze : undefined).forEach((event) => void this.#emit(event))
  }

  #objects() {
    const at = Date.now()
    if (!this.#ready(at) || !this.#available) return
    const frame: ObjectFrame = { at, phones: this.#o.detectors.phoneScores(this.#o.video, this.#nextTimestamp()) }
    this.#o.onFrame?.({ kind: 'objects', frame })
    this.#o.rules.objects(frame).forEach((event) => void this.#emit(event))
  }

  async #emit(event: CameraEvent) {
    this.#o.onEvent(event, event.photo ? await this.#photo() : undefined)
  }

  #photo(): Promise<Blob | undefined> {
    const { video } = this.#o
    const scale = Math.min(1, PHOTO_WIDTH / video.videoWidth)
    const canvas = document.createElement('canvas')
    canvas.width = Math.round(video.videoWidth * scale)
    canvas.height = Math.round(video.videoHeight * scale)
    canvas.getContext('2d')?.drawImage(video, 0, 0, canvas.width, canvas.height)
    return new Promise((resolve) => canvas.toBlob((blob) => resolve(blob ?? undefined), 'image/jpeg', 0.8))
  }
}
