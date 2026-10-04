import { FaceLandmarker, FilesetResolver, ObjectDetector, type NormalizedLandmark } from '@mediapipe/tasks-vision'
import { gazeSample, type GazeSample } from './gaze'

/** The largest face in the frame, as fractions of the image (x, y of the top left corner, width, height). */
export type FaceBox = { x: number; y: number; width: number; height: number }

/** Where the MediaPipe runtime (WebAssembly) and the two models are served from. */
export type ModelAssets = { wasmBase: string; faceLandmarker: string; objectDetector: string }

export type Detectors = {
  /** Faces in the frame (up to 4), and where the largest one (the candidate) looks. */
  faces(video: HTMLVideoElement, timestamp: number): { count: number; gaze: GazeSample | undefined; box?: FaceBox }
  /** Scores of the phones in the frame. */
  phoneScores(video: HTMLVideoElement, timestamp: number): number[]
  close(): void
}

/**
 * Face detections are kept from this confidence. MediaPipe's default (0.5) missed clear, well-lit
 * faces in our tests; 0.4 found every face without finding faces in empty scenes.
 */
const MIN_FACE_CONFIDENCE = 0.4

/**
 * Loads MediaPipe's face landmarker and object detector (EfficientDet-Lite0, COCO classes, limited
 * to "cell phone"). They run on the candidate's computer: no image leaves it unless an event needs
 * a photo.
 */
export async function loadDetectors(assets: ModelAssets, delegate: 'CPU' | 'GPU' = 'CPU'): Promise<Detectors> {
  const vision = await FilesetResolver.forVisionTasks(assets.wasmBase)
  const [face, objects] = await Promise.all([
    FaceLandmarker.createFromOptions(vision, {
      baseOptions: { modelAssetPath: assets.faceLandmarker, delegate },
      runningMode: 'VIDEO',
      numFaces: 4,
      minFaceDetectionConfidence: MIN_FACE_CONFIDENCE,
      outputFaceBlendshapes: true,
      outputFacialTransformationMatrixes: true,
    }),
    ObjectDetector.createFromOptions(vision, {
      baseOptions: { modelAssetPath: assets.objectDetector, delegate },
      runningMode: 'VIDEO',
      categoryAllowlist: ['cell phone'],
      scoreThreshold: 0.25,
      maxResults: 3,
    }),
  ])
  return {
    faces(video, timestamp) {
      const result = face.detectForVideo(video, timestamp)
      const count = result.faceLandmarks.length
      if (count === 0) return { count, gaze: undefined }
      const largest = result.faceLandmarks.reduce((best, landmarks, i) => (width(landmarks) > width(result.faceLandmarks[best]) ? i : best), 0)
      const blendshapes = Object.fromEntries(result.faceBlendshapes[largest]?.categories.map((c) => [c.categoryName, c.score]) ?? [])
      const matrix = result.facialTransformationMatrixes[largest]?.data
      return { count, gaze: matrix ? gazeSample(blendshapes, matrix) : undefined, box: boxOf(result.faceLandmarks[largest]) }
    },
    phoneScores: (video, timestamp) =>
      objects.detectForVideo(video, timestamp).detections.map((detection) => detection.categories[0]?.score ?? 0),
    close() {
      face.close()
      objects.close()
    },
  }
}

/** The box around a face's landmarks. */
function boxOf(landmarks: NormalizedLandmark[]): FaceBox {
  const xs = landmarks.map((l) => l.x)
  const ys = landmarks.map((l) => l.y)
  const x = Math.min(...xs)
  const y = Math.min(...ys)
  return { x, y, width: Math.max(...xs) - x, height: Math.max(...ys) - y }
}

/** Width of a face in the image, from its landmarks (0…1). */
function width(landmarks: NormalizedLandmark[]) {
  let min = 1
  let max = 0
  for (const { x } of landmarks) {
    min = Math.min(min, x)
    max = Math.max(max, x)
  }
  return max - min
}
