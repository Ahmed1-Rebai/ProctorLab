import { FaceLandmarker, FilesetResolver, ObjectDetector } from '@mediapipe/tasks-vision'

/** Where the MediaPipe runtime (WebAssembly) and the two models are served from. */
export type ModelAssets = { wasmBase: string; faceLandmarker: string; objectDetector: string }

export type Detectors = {
  /** Faces in the frame (up to 4). */
  countFaces(video: HTMLVideoElement, timestamp: number): number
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
    }),
    ObjectDetector.createFromOptions(vision, {
      baseOptions: { modelAssetPath: assets.objectDetector, delegate },
      runningMode: 'VIDEO',
      categoryAllowlist: ['cell phone'],
      scoreThreshold: 0.3,
      maxResults: 3,
    }),
  ])
  return {
    countFaces: (video, timestamp) => face.detectForVideo(video, timestamp).faceLandmarks.length,
    phoneScores: (video, timestamp) =>
      objects.detectForVideo(video, timestamp).detections.map((detection) => detection.categories[0]?.score ?? 0),
    close() {
      face.close()
      objects.close()
    },
  }
}
