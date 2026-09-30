import { useCallback, useEffect, useRef, useState } from 'react'
import { chooseCamera, isVirtualCamera, type MediaFacts } from '../shared/system-check'

export type MediaCheck = { facts: MediaFacts | undefined; preview: MediaStream | undefined; recheck: () => void }

/**
 * Opens the microphone and a real camera (never a virtual one when a real one exists), and keeps
 * the camera open for the preview until the component using it goes away.
 */
export function useMediaCheck(): MediaCheck {
  const [facts, setFacts] = useState<MediaFacts>()
  const [preview, setPreview] = useState<MediaStream>()
  const tracks = useRef<MediaStreamTrack[]>([])
  const generation = useRef(0)

  const stop = () => {
    tracks.current.forEach((track) => track.stop())
    tracks.current = []
  }

  const recheck = useCallback(() => {
    const current = ++generation.current
    stop()
    void openMedia().then((result) => {
      // A newer check started, or the screen was left, while this one was waiting.
      if (current !== generation.current) {
        result.tracks.forEach((track) => track.stop())
        return
      }
      tracks.current = result.tracks
      setFacts(result.facts)
      setPreview(result.video)
    })
  }, [])

  useEffect(() => {
    recheck()
    return () => {
      generation.current++
      stop()
    }
  }, [recheck])

  // While the camera or microphone is missing, try again every 5 s (the candidate may be plugging it in).
  const failing = facts !== undefined && (!facts.camera || facts.virtualCamera || !facts.microphone)
  useEffect(() => {
    if (!failing) return
    const timer = setInterval(recheck, 5000)
    return () => clearInterval(timer)
  }, [failing, recheck])

  return { facts, preview, recheck }
}

async function openMedia() {
  const tracks: MediaStreamTrack[] = []
  let microphone = false
  try {
    const audio = await navigator.mediaDevices.getUserMedia({ audio: true })
    tracks.push(...audio.getTracks())
    microphone = audio.getAudioTracks().length > 0
  } catch {
    // No microphone, or it is in use or blocked.
  }

  const cameras = (await navigator.mediaDevices.enumerateDevices()).filter((device) => device.kind === 'videoinput')
  const choice = chooseCamera(cameras)
  let video: MediaStream | undefined
  if (!choice.onlyVirtual) {
    try {
      video = await navigator.mediaDevices.getUserMedia({
        video: choice.deviceId ? { deviceId: { exact: choice.deviceId } } : true,
      })
      tracks.push(...video.getTracks())
    } catch {
      // No camera, or it is in use or blocked.
    }
  }
  const label = video?.getVideoTracks()[0]?.label ?? ''
  const facts: MediaFacts = {
    microphone,
    camera: choice.onlyVirtual || video !== undefined,
    virtualCamera: choice.onlyVirtual || (video !== undefined && isVirtualCamera(label)),
  }
  return { facts, video, tracks }
}
