import { FaceDetector, FilesetResolver } from '@mediapipe/tasks-vision'

/** What the phone sees of the candidate's face, to guide the selfie (the server decides). */
export type FaceReading = {
  count: number
  /** Width of the face as a share of the frame's width. */
  size: number
  /** Distance of the face's centre from where the oval is drawn (a little above the middle), as a share of the frame. */
  offCentre: number
  /**
   * How far the head is turned: the nose's offset from the middle of the eyes and mouth, in horizontal eye distances (about
   * 0 facing the camera), measured as the server measures it on the photo.
   */
  turn: number
}

export type FaceGuide = { read(video: HTMLVideoElement, timestamp: number): FaceReading; close(): void }

const BASE = '/mediapipe'

/** The centre of the selfie's oval in the viewfinder (SelfieStep draws it at 150, 185 of 300 × 400). */
export const OVAL = { x: 0.5, y: 0.46 }

/** BlazeFace (MediaPipe, 230 KB), run in the phone's browser. Loaded only for the selfie. */
export async function loadFaceGuide(): Promise<FaceGuide> {
  const vision = await FilesetResolver.forVisionTasks(BASE)
  const detector = await FaceDetector.createFromOptions(vision, {
    baseOptions: { modelAssetPath: `${BASE}/blaze_face_short_range.tflite`, delegate: 'CPU' },
    runningMode: 'VIDEO',
    minDetectionConfidence: 0.5,
  })
  return {
    read(video, timestamp) {
      const { detections } = detector.detectForVideo(video, timestamp)
      if (detections.length === 0) return { count: 0, size: 0, offCentre: 1, turn: 0 }
      const largest = detections.reduce((a, b) => ((b.boundingBox?.width ?? 0) > (a.boundingBox?.width ?? 0) ? b : a))
      const box = largest.boundingBox!
      const w = video.videoWidth
      const h = video.videoHeight
      const cx = (box.originX + box.width / 2) / w
      const cy = (box.originY + box.height / 2) / h
      // Keypoints: right eye, left eye, nose tip, mouth, right ear, left ear (normalized).
      const [eyeA, eyeB, nose, mouth] = largest.keypoints
      let turn = 0
      if (eyeA && eyeB && nose && mouth) {
        const eyeDistance = Math.max(1, Math.abs(eyeA.x - eyeB.x) * w)
        const midline = ((eyeA.x + eyeB.x) / 2 + mouth.x) / 2
        turn = ((nose.x - midline) * w) / eyeDistance
      }
      return { count: detections.length, size: box.width / w, offCentre: Math.hypot(cx - OVAL.x, cy - OVAL.y), turn }
    },
    close: () => detector.close(),
  }
}
