import { useEffect, useRef, useState } from 'react'

export type CameraStatus = 'starting' | 'live' | 'unavailable'

/** Whether this page may use the camera at all: only over HTTPS (or on localhost), in a browser that has it. */
export function cameraPossible() {
  return window.isSecureContext && Boolean(navigator.mediaDevices?.getUserMedia)
}

/** The phone's front ("user") or back ("environment") camera, shown in the returned video element. */
export function useCamera(facing: 'user' | 'environment', enabled = true) {
  const videoRef = useRef<HTMLVideoElement>(null)
  const [status, setStatus] = useState<CameraStatus>(cameraPossible() ? 'starting' : 'unavailable')

  useEffect(() => {
    if (!enabled || !cameraPossible()) return
    let stream: MediaStream | undefined
    let stopped = false
    setStatus('starting')
    navigator.mediaDevices
      .getUserMedia({
        audio: false,
        video: { facingMode: { ideal: facing }, width: { ideal: 1920 }, height: { ideal: 1440 } },
      })
      .then(async (s) => {
        if (stopped) {
          s.getTracks().forEach((t) => t.stop())
          return
        }
        stream = s
        const video = videoRef.current
        if (!video) return
        video.srcObject = s
        await video.play().catch(() => undefined)
        setStatus('live')
      })
      .catch(() => {
        if (!stopped) setStatus('unavailable')
      })
    return () => {
      stopped = true
      stream?.getTracks().forEach((t) => t.stop())
    }
  }, [facing, enabled])

  return { videoRef, status }
}
