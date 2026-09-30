import { CameraProctor } from '@proctorlab/proctoring/camera'
import { loadDetectors, type Detectors } from '@proctorlab/proctoring/detectors'
import type { CameraEvent } from '@proctorlab/proctoring/rules'
import { useEffect, useState } from 'react'
import { chooseCamera } from '../shared/system-check'

export type CameraStatus = 'starting' | 'watching' | 'unavailable'

/** Before trying the camera again after it failed or was unplugged. */
const RETRY_MS = 5000

let detectors: Promise<Detectors> | undefined

/** The detectors load once (a few megabytes of models, from the app's own files). */
function sharedDetectors() {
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

/**
 * While the exam runs: the camera is watched on this computer (faces and phones), and the events go
 * to the main process with a photo when needed. Returns the stream for the self-view.
 */
export function useCameraProctoring(active: boolean) {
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
        const cameras = (await navigator.mediaDevices.enumerateDevices()).filter((device) => device.kind === 'videoinput')
        const choice = chooseCamera(cameras)
        if (choice.onlyVirtual) return unavailable('virtual camera only')
        media = await navigator.mediaDevices.getUserMedia({
          video: { ...(choice.deviceId ? { deviceId: { exact: choice.deviceId } } : {}), width: { ideal: 640 }, height: { ideal: 480 } },
        })
      } catch {
        return unavailable('camera not available')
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
  }, [active])

  return { status, stream }
}
