import { CameraIcon, RotateCcwIcon } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import { cn } from '@proctorlab/ui/lib/utils'
import { sendDocument, type CheckView, type DocumentType } from './api'
import { cameraPossible, useCamera } from './camera'
import { fromFile, grab, type Region } from './photos'
import type { StepProps } from './SelfieStep'
import { FileCapture, MainButton, Shell, Verdict, Viewfinder } from './ui'

const TYPES: { value: DocumentType; label: string }[] = [
  { value: 'NATIONAL_ID', label: 'ID card' },
  { value: 'PASSPORT', label: 'Passport' },
  { value: 'STUDENT_CARD', label: 'Student card' },
  { value: 'DRIVING_LICENCE', label: 'Driving licence' },
  { value: 'OTHER', label: 'Other' },
]

/** The card's frame in the viewfinder, as fractions of it: an ID-1 card (85.6 × 54 mm) across 86 % of the width. */
const FRAME = { x: 0.07, width: 0.86, ratio: 85.6 / 54 }

/** The part of the camera's picture inside the frame (with a margin), whatever part of it the viewfinder shows. */
function frameRegion(video: HTMLVideoElement): Region {
  const box = video.getBoundingClientRect()
  const scale = Math.max(box.width / video.videoWidth, box.height / video.videoHeight)
  const shownWidth = video.videoWidth * scale
  const shownHeight = video.videoHeight * scale
  const frameWidth = box.width * FRAME.width
  const frameHeight = frameWidth / FRAME.ratio
  const margin = 0.08
  const left = (shownWidth - box.width) / 2 + box.width * FRAME.x - frameWidth * margin
  const top = (shownHeight - box.height) / 2 + (box.height - frameHeight) / 2 - frameHeight * margin
  const clamp = (v: number) => Math.min(1, Math.max(0, v))
  const x = clamp(left / shownWidth)
  const y = clamp(top / shownHeight)
  return {
    x,
    y,
    width: Math.min(1 - x, (frameWidth * (1 + 2 * margin)) / shownWidth),
    height: Math.min(1 - y, (frameHeight * (1 + 2 * margin)) / shownHeight),
  }
}

/** The identity document: its type, then a photo of the side with the holder's photo, compared with the selfie. */
export function DocumentStep({ exam, steps, step, onDone }: StepProps) {
  const live = cameraPossible()
  const [type, setType] = useState<DocumentType>('NATIONAL_ID')
  const [photo, setPhoto] = useState<Blob>()
  const [preview, setPreview] = useState<string>()
  const [sending, setSending] = useState(false)
  const [result, setResult] = useState<CheckView>()
  const [error, setError] = useState<unknown>()
  const { videoRef, status } = useCamera('environment', live && !photo)
  const fallback = !live || status === 'unavailable'
  const previewUrl = useRef<string>(undefined)

  useEffect(() => () => { if (previewUrl.current) URL.revokeObjectURL(previewUrl.current) }, [])

  function use(blob: Blob) {
    if (previewUrl.current) URL.revokeObjectURL(previewUrl.current)
    previewUrl.current = URL.createObjectURL(blob)
    setPreview(previewUrl.current)
    setPhoto(blob)
  }

  async function send() {
    if (!photo) return
    setSending(true)
    setError(undefined)
    try {
      setResult(await sendDocument(type, photo))
    } catch (e) {
      setError(e)
    } finally {
      setSending(false)
    }
  }

  function again() {
    setResult(undefined)
    setPhoto(undefined)
    setPreview(undefined)
  }

  const footer = result ? (
    result.status === 'FAILED'
      ? <MainButton onClick={again}><RotateCcwIcon /> Take it again</MainButton>
      : <MainButton onClick={onDone}>Continue</MainButton>
  ) : photo ? (
    <div className="grid grid-cols-[auto_1fr] gap-2">
      <Button variant="secondary" size="lg" className="h-12" onClick={again} disabled={sending}><RotateCcwIcon /> Retake</Button>
      <MainButton onClick={send} disabled={sending}>{sending ? 'Checking…' : 'Use this photo'}</MainButton>
    </div>
  ) : fallback ? (
    <FileCapture facing="environment" label="Photograph your document" onPhoto={async (file) => use(await fromFile(file))} />
  ) : (
    <MainButton disabled={status !== 'live'} onClick={async () => {
      const video = videoRef.current
      if (video?.videoWidth) use(await grab(video, frameRegion(video)))
    }}>
      <CameraIcon /> Take the photo
    </MainButton>
  )

  return (
    <Shell exam={exam} steps={steps} step={step} dark footer={footer}>
      <h1 className="mt-6 text-xl font-semibold tracking-tight">Your identity document</h1>
      {!result && !photo && (
        <>
          <div role="radiogroup" aria-label="Type of document" className="-mx-4 mt-4 flex gap-2 overflow-x-auto px-4 pb-1">
            {TYPES.map((t) => (
              <button key={t.value} type="button" role="radio" aria-checked={type === t.value} onClick={() => setType(t.value)}
                className={cn('shrink-0 rounded-full border px-3.5 py-1.5 text-sm transition-colors',
                  type === t.value ? 'border-primary bg-primary text-primary-foreground' : 'border-white/15 text-muted-foreground')}>
                {t.label}
              </button>
            ))}
          </div>
          <p className="mt-3 text-sm text-muted-foreground">
            The side with your photo, flat, filling the frame. Tilt it a little if the light makes a glare on it.
          </p>
        </>
      )}

      {preview ? (
        <figure className="mt-4 overflow-hidden rounded-2xl bg-black"><img src={preview} alt="Your document" className="block w-full" /></figure>
      ) : !fallback && (
        <Viewfinder videoRef={videoRef} aspect="3 / 4">
          <svg viewBox="0 0 300 400" preserveAspectRatio="none" className="absolute inset-0 size-full" aria-hidden="true">
            <defs>
              <mask id="card-frame">
                <rect width="300" height="400" fill="white" />
                <rect x={300 * FRAME.x} y={200 - (300 * FRAME.width) / FRAME.ratio / 2} width={300 * FRAME.width}
                  height={(300 * FRAME.width) / FRAME.ratio} rx="10" fill="black" />
              </mask>
            </defs>
            <rect width="300" height="400" fill="rgb(8 14 38 / 0.6)" mask="url(#card-frame)" />
            <rect x={300 * FRAME.x} y={200 - (300 * FRAME.width) / FRAME.ratio / 2} width={300 * FRAME.width}
              height={(300 * FRAME.width) / FRAME.ratio} rx="10" fill="none" stroke="white" strokeWidth="2" strokeDasharray="14 8" />
          </svg>
        </Viewfinder>
      )}

      {result && <Verdict check={result} passedText="Your document matches your selfie" />}
      {error !== undefined && <div className="mt-4"><ProblemMessage error={error} /></div>}
    </Shell>
  )
}
