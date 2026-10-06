import { CameraIcon, RotateCcwIcon } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { cn } from '@proctorlab/ui/lib/utils'
import { sendSelfie, type CheckView } from './api'
import { cameraPossible, useCamera } from './camera'
import type { FaceGuide, FaceReading } from './faceGuide'
import { fromFile, grab } from './photos'
import { FileCapture, MainButton, Shell, Verdict, Viewfinder } from './ui'

export type StepProps = { exam: string; steps: string[]; step: number; onDone: () => void }

/** The three photos of the live selfie. */
type Phase = 0 | 1 | 2

/** How long the right pose must be held before the photo is taken (ms). */
const HOLD = [700, 250, 250]

/** Thresholds of the guide; a little stricter than the server's, so that a photo the phone takes passes there. */
const STRAIGHT = 0.12
const TURNED = 0.36
const MIN_SIZE = 0.2

/** What to tell the candidate now, and whether the pose is right for this photo. */
function guidance(reading: FaceReading, phase: Phase, firstTurn: number): { hint: string; ok: boolean } {
  if (reading.count === 0) return { hint: 'Put your face in the oval', ok: false }
  if (reading.count > 1) return { hint: 'Only you should be in the picture', ok: false }
  if (phase === 0) {
    if (reading.size < MIN_SIZE) return { hint: 'Bring the phone a little closer', ok: false }
    if (reading.size > 0.8) return { hint: 'Hold the phone a little further away', ok: false }
    if (reading.offCentre > 0.2) return { hint: 'Centre your face in the oval', ok: false }
    if (Math.abs(reading.turn) > STRAIGHT) return { hint: 'Look straight at the camera', ok: false }
    return { hint: 'Hold still…', ok: true }
  }
  const wanted = phase === 1 ? 0 : -Math.sign(firstTurn)
  const turned = Math.abs(reading.turn) >= TURNED && (wanted === 0 || Math.sign(reading.turn) === wanted)
  const ask = phase === 1 ? 'Turn your head slowly to one side' : 'Now slowly to the other side'
  return { hint: turned ? 'Hold it…' : ask, ok: turned }
}

const PROMPTS = [
  'Look straight at the camera',
  'Turn your head to one side',
  'Now turn it to the other side',
]

/** The live selfie: facing the camera, then the head turned one way and the other, taken by themselves when the pose is right. */
export function SelfieStep({ exam, steps, step, onDone }: StepProps) {
  const live = cameraPossible()
  const [cameraRefused, setCameraRefused] = useState(false)
  const { videoRef, status } = useCamera('user', live && !cameraRefused)
  const [guide, setGuide] = useState<FaceGuide | 'loading' | 'failed'>('loading')
  const [frames, setFrames] = useState<Blob[]>([])
  const [hint, setHint] = useState('Starting the camera…')
  const [hold, setHold] = useState(0)
  const [sending, setSending] = useState(false)
  const [result, setResult] = useState<CheckView>()
  const [error, setError] = useState<unknown>()
  const firstTurn = useRef(0)
  const phase = Math.min(frames.length, 2) as Phase

  useEffect(() => {
    if (status === 'unavailable' && live) setCameraRefused(true)
  }, [status, live])

  // The face guide is optional: without it, the candidate takes the three photos with the button.
  useEffect(() => {
    if (!live) return
    let current: FaceGuide | undefined
    let cancelled = false
    const timeout = setTimeout(() => !current && setGuide('failed'), 12_000)
    import('./faceGuide')
      .then(({ loadFaceGuide }) => loadFaceGuide())
      .then((g) => {
        if (cancelled) g.close()
        else {
          current = g
          setGuide(g)
        }
      })
      .catch(() => !cancelled && setGuide('failed'))
    return () => {
      cancelled = true
      clearTimeout(timeout)
      current?.close()
    }
  }, [live])

  async function take() {
    const video = videoRef.current
    if (!video || !video.videoWidth) return
    const frame = await grab(video)
    setFrames((f) => (f.length < 3 ? [...f, frame] : f))
  }

  // Watches the face ~10 times a second and takes each photo once the pose has been held.
  useEffect(() => {
    if (typeof guide !== 'object' || status !== 'live' || frames.length >= 3 || result) return
    const video = videoRef.current!
    let since = 0
    let last = 0
    let frame = 0
    let taking = false
    const tick = (now: number) => {
      frame = requestAnimationFrame(tick)
      if (now - last < 100 || taking || !video.videoWidth) return
      last = now
      let reading: FaceReading
      try {
        reading = guide.read(video, now)
      } catch {
        return
      }
      const { hint, ok } = guidance(reading, phase, firstTurn.current)
      setHint(hint)
      if (!ok) {
        since = 0
        setHold(0)
        return
      }
      since ||= now
      const held = Math.min(1, (now - since) / HOLD[phase])
      setHold(held)
      if (held >= 1) {
        taking = true
        if (phase === 1) firstTurn.current = reading.turn
        take().finally(() => {
          since = 0
          taking = false
          setHold(0)
        })
      }
    }
    frame = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(frame)
  }, [guide, status, phase, frames.length, result])

  // The three photos are there: the server checks them.
  useEffect(() => {
    if (frames.length !== 3 || result || sending) return
    setSending(true)
    setError(undefined)
    sendSelfie(frames)
      .then(setResult)
      .catch((e) => {
        setError(e)
        setFrames([])
      })
      .finally(() => setSending(false))
  }, [frames])

  function again() {
    setResult(undefined)
    setFrames([])
    firstTurn.current = 0
  }

  const footer = result ? (
    result.status === 'FAILED'
      ? <MainButton onClick={again}><RotateCcwIcon /> Take the selfie again</MainButton>
      : <MainButton onClick={onDone}>Continue</MainButton>
  ) : !live || cameraRefused ? (
    <FileCapture facing="user" disabled={sending} label={sending ? 'Checking…' : `Photo ${frames.length + 1} of 3`}
      onPhoto={async (file) => {
        const photo = await fromFile(file)
        setFrames((f) => [...f, photo])
      }} />
  ) : guide === 'failed' ? (
    <MainButton disabled={status !== 'live' || sending} onClick={take}><CameraIcon /> {sending ? 'Checking…' : `Take photo ${frames.length + 1} of 3`}</MainButton>
  ) : null

  return (
    <Shell exam={exam} steps={steps} step={step} dark footer={footer}>
      <h1 className="mt-6 text-xl font-semibold tracking-tight">{result ? 'Your selfie' : sending ? 'Checking your selfie…' : PROMPTS[phase]}</h1>

      {!live || cameraRefused ? (
        <div className="mt-4 space-y-3 text-sm text-muted-foreground">
          <p>{cameraRefused ? 'The camera could not start here, so your phone\'s camera app takes the photos.' : 'Your phone\'s camera app takes the photos.'}</p>
          <ol className="space-y-2">
            {['Facing the camera, your whole face visible', 'Your head turned to the left', 'Your head turned to the right'].map((text, i) => (
              <li key={text} className={cn('flex gap-3 rounded-xl border p-3', i < frames.length && 'border-success/40 text-success', i === frames.length && 'border-primary text-foreground')}>
                <span className="font-medium">{i + 1}</span> {text}
              </li>
            ))}
          </ol>
        </div>
      ) : (
        <Viewfinder videoRef={videoRef} mirrored aspect="3 / 4">
          <FaceOval hold={hold} done={frames.length} />
          {!result && (
            <p className="absolute inset-x-4 bottom-4 rounded-full bg-black/55 px-4 py-2 text-center text-sm font-medium text-white backdrop-blur" aria-live="polite">
              {sending ? 'Checking…' : guide === 'failed' ? PROMPTS[phase] : status === 'live' ? hint : 'Starting the camera…'}
            </p>
          )}
        </Viewfinder>
      )}

      {result && <Verdict check={result} passedText="It is you, and you are live" />}
      {error !== undefined && <div className="mt-4"><ProblemMessage error={error} /></div>}
    </Shell>
  )
}

/** The oval the face goes in, darkened around; its outline fills while the pose is held, one dot per photo taken. */
function FaceOval({ hold, done }: { hold: number; done: number }) {
  return (
    <svg viewBox="0 0 300 400" className="absolute inset-0 size-full" aria-hidden="true" preserveAspectRatio="xMidYMid slice">
      <defs>
        <mask id="face-oval">
          <rect width="300" height="400" fill="white" />
          <ellipse cx="150" cy="185" rx="96" ry="128" fill="black" />
        </mask>
      </defs>
      <rect width="300" height="400" fill="rgb(8 14 38 / 0.6)" mask="url(#face-oval)" />
      <ellipse cx="150" cy="185" rx="96" ry="128" fill="none" stroke="rgb(255 255 255 / 0.5)" strokeWidth="2" />
      <ellipse cx="150" cy="185" rx="96" ry="128" fill="none" style={{ stroke: 'var(--primary)' }} strokeWidth="4" strokeLinecap="round"
        pathLength={1} strokeDasharray={`${hold} 1`} />
      {[0, 1, 2].map((i) => (
        <circle key={i} cx={132 + i * 18} cy="30" r="5" style={{ fill: i < done ? 'var(--success)' : 'rgb(255 255 255 / 0.35)' }} />
      ))}
    </svg>
  )
}
