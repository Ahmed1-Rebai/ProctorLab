import { CameraProctor } from '@proctorlab/proctoring/camera'
import { loadDetectors, type Detectors } from '@proctorlab/proctoring/detectors'
import type { Calibration } from '@proctorlab/proctoring/gaze'
import type { CameraEvent } from '@proctorlab/proctoring/rules'
import { useEffect, useState } from 'react'
import { chooseCamera } from '../shared/system-check'

export type CameraStatus = 'starting' | 'watching' | 'unavailable'

/** Before trying the camera again after it failed or was unplugged. */
const RETRY_MS = 5000

let detectors: Promise<Detectors> | undefined

/** The detectors load once (a few megabytes of models, from the app's own files). */
export function sharedDetectors() {
  const base = new URL('mediapipe/', document.baseURI).href
  detectors ??= loadDetectors({
    wasmBase: base.replace(/\/$/, ''),
    faceLandmarker: `${base}face_landmarker.task`,
    objectDetector: `${base}efficientdet_lite0.tflite`,
  })
  return detectors
}

const report = (type: CameraEvent['type'] | 'CAMERA_UNAVAILABLE' | 'CAMERA_RESTORED', at: number, data?: Record<string, unknown>, photo?: Uint8Array) =>
  window.proctorlab.cameraEvent({ type, at: new Date(at).toISOString(), ...(data ? { data } : {}) }, photo)

/** Opens a real camera (never a virtual one when a real one exists), at webcam resolution. */
export async function openRealCamera(): Promise<MediaStream> {
  const cameras = (await navigator.mediaDevices.enumerateDevices()).filter((device) => device.kind === 'videoinput')
  const choice = chooseCamera(cameras)
  if (choice.onlyVirtual) throw new Error('virtual camera only')
  return navigator.mediaDevices.getUserMedia({
    video: { ...(choice.deviceId ? { deviceId: { exact: choice.deviceId } } : {}), width: { ideal: 640 }, height: { ideal: 480 } },
  })
}

/** A JPEG of the current video image (at most 640 px wide). */
export function snapshot(video: HTMLVideoElement): Promise<Uint8Array> {
  const scale = Math.min(1, 640 / video.videoWidth)
  const canvas = document.createElement('canvas')
  canvas.width = Math.round(video.videoWidth * scale)
  canvas.height = Math.round(video.videoHeight * scale)
  canvas.getContext('2d')?.drawImage(video, 0, 0, canvas.width, canvas.height)
  return new Promise((resolve, reject) => canvas.toBlob((blob) => blob
    ? void blob.arrayBuffer().then((buffer) => resolve(new Uint8Array(buffer)))
    : reject(new Error('The photo could not be taken.')), 'image/jpeg', 0.85))
}

/**
 * While the exam runs: the camera is watched on this computer (faces, phones, and gaze against the
 * candidate's calibration), and the events go to the main process with a photo when needed. Returns
 * the stream for the self-view.
 */
export function useCameraProctoring(active: boolean, calibration: Calibration | undefined) {
  const [status, setStatus] = useState<CameraStatus>('starting')
  const [stream, setStream] = useState<MediaStream>()

  useEffect(() => {
    if (!active) return
    let stopped = false
    let proctor: CameraProctor | undefined
    let media: MediaStream | undefined
    let retry: ReturnType<typeof setTimeout> | undefined
    let reportedUnavailable = false

    const unavailable = (reason: string) => {
      if (stopped) return
      setStatus('unavailable')
      setStream(undefined)
      if (!reportedUnavailable) void report('CAMERA_UNAVAILABLE', Date.now(), { reason })
      reportedUnavailable = true
      cleanup()
      retry = setTimeout(() => void start(), RETRY_MS)
    }

    const cleanup = () => {
      proctor?.stop()
      proctor = undefined
      media?.getTracks().forEach((track) => track.stop())
      media = undefined
    }

    async function start() {
      try {
        media = await openRealCamera()
      } catch (error) {
        return unavailable(error instanceof Error && error.message === 'virtual camera only' ? error.message : 'camera not available')
      }
      if (stopped) return cleanup()
      const video = Object.assign(document.createElement('video'), { muted: true, playsInline: true, srcObject: media })
      await video.play().catch(() => undefined)
      let loaded: Detectors
      try {
        loaded = await sharedDetectors()
      } catch (error) {
        return unavailable(`detectors could not start: ${error instanceof Error ? error.message : error}`)
      }
      if (stopped) return cleanup()
      media.getVideoTracks()[0]?.addEventListener('ended', () => unavailable('camera disconnected'))
      proctor = new CameraProctor({
        video,
        detectors: loaded,
        calibration,
        scanAccessories: async (images) => window.proctorlab.scanAccessories(await Promise.all(images.map(async (image) => new Uint8Array(await image.arrayBuffer())))),
        onEvent: (event, photo) => void (async () => {
          const bytes = photo ? new Uint8Array(await photo.arrayBuffer()) : undefined
          await report(event.type, event.at, event.data, bytes)
        })(),
        onCameraChange: (available, at) => {
          if (!available) unavailable('no image from the camera')
          else void report('CAMERA_RESTORED', at)
        },
      })
      proctor.start()
      if (reportedUnavailable) void report('CAMERA_RESTORED', Date.now())
      reportedUnavailable = false
      setStream(media)
      setStatus('watching')
    }

    void start()
    return () => {
      stopped = true
      clearTimeout(retry)
      cleanup()
    }
  }, [active, calibration])

  return { status, stream }
}
