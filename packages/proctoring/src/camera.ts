import type { Detectors, FaceBox } from './detectors'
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
  /**
   * Scans a JPEG image (the whole frame, and in turn the head and shoulders, enlarged) for headphones, earbuds and phones the
   * detector's fixed classes miss. Slow (about a second), so it is asked only every few seconds. Without it, those
   * are not checked.
   */
  scanAccessories?: (images: Blob[]) => Promise<{ phone: number; headphones: number }>
  accessoryIntervalMs?: number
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
  readonly #o: Required<Omit<CameraProctorOptions, 'onCameraChange' | 'onFrame' | 'calibration' | 'scanAccessories'>> & Pick<CameraProctorOptions, 'onCameraChange' | 'onFrame' | 'scanAccessories'>
  readonly #gaze: GazeRules | undefined
  #timers: ReturnType<typeof setInterval>[] = []
  #lastVideoTime = -1
  #lastNewFrameAt = Date.now()
  #available = true
  #timestamp = 0
  #lastBox: FaceBox | undefined
  #scanning = false
  #headTurn = false

  constructor(options: CameraProctorOptions) {
    this.#o = { rules: new CameraRules(), faceIntervalMs: 200, objectIntervalMs: 666, accessoryIntervalMs: 5000, ...options }
    this.#gaze = options.calibration ? new GazeRules(options.calibration) : undefined
  }

  start() {
    this.stop()
    this.#lastNewFrameAt = Date.now()
    this.#timers.push(setInterval(() => this.#face(), this.#o.faceIntervalMs))
    this.#timers.push(setInterval(() => this.#objects(), this.#o.objectIntervalMs))
    if (this.#o.scanAccessories) this.#timers.push(setInterval(() => void this.#accessories(), this.#o.accessoryIntervalMs))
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
    const { count, gaze, box } = this.#o.detectors.faces(this.#o.video, this.#nextTimestamp())
    this.#lastBox = count > 0 ? box : undefined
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

  async #accessories() {
    if (this.#scanning || !this.#o.scanAccessories || !this.#ready(Date.now()) || !this.#available) return
    this.#scanning = true
    try {
      // The whole frame and the head and shoulders, enlarged (earbuds are a few pixels in the whole frame), in turn:
      // each scan costs about 0.4 s of CPU per image.
      const head = this.#lastBox && headRegion(this.#lastBox)
      const images = [await this.#jpeg(head && this.#headTurn ? head : undefined)]
      this.#headTurn = !this.#headTurn
      const { phone, headphones } = await this.#o.scanAccessories(images)
      const at = Date.now()
      this.#o.rules.accessories({ at, phone, headphones }).forEach((event) => void this.#emit(event))
    } catch {
      // The detector was busy or not available (its model missing): the next interval tries again.
    } finally {
      this.#scanning = false
    }
  }

  async #emit(event: CameraEvent) {
    this.#o.onEvent(event, event.photo ? await this.#photo() : undefined)
  }

  /** A JPEG of the frame, or of a region of it (fractions), at most 768 px wide (the detector's input is 768). */
  #jpeg(region: FaceBox | undefined): Promise<Blob> {
    const { video } = this.#o
    const sx = region ? region.x * video.videoWidth : 0
    const sy = region ? region.y * video.videoHeight : 0
    const sw = region ? region.width * video.videoWidth : video.videoWidth
    const sh = region ? region.height * video.videoHeight : video.videoHeight
    const scale = Math.min(768 / sw, region ? 3 : 1)
    const canvas = document.createElement('canvas')
    canvas.width = Math.max(1, Math.round(sw * scale))
    canvas.height = Math.max(1, Math.round(sh * scale))
    canvas.getContext('2d')?.drawImage(video, sx, sy, sw, sh, 0, 0, canvas.width, canvas.height)
    return new Promise((resolve, reject) => canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error('no image'))), 'image/jpeg', 0.9))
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

/** The head with its ears and the shoulders around it: the face box, 2.2 times wider and 2.4 times higher, kept in the frame. */
export function headRegion(face: FaceBox): FaceBox {
  const width = Math.min(1, face.width * 2.2)
  const height = Math.min(1, face.height * 2.4)
  const x = Math.max(0, Math.min(1 - width, face.x + face.width / 2 - width / 2))
  const y = Math.max(0, Math.min(1 - height, face.y + face.height / 2 - height * 0.42))
  return { x, y, width, height }
}
