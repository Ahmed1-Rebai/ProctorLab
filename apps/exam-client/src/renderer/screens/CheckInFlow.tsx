import { attemptKeys } from '@proctorlab/api-client'
import { averageSample, TARGETS, type Calibration, type GazeSample, type Target } from '@proctorlab/proctoring/gaze'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@proctorlab/ui/components/card'
import { Checkbox } from '@proctorlab/ui/components/checkbox'
import { Label } from '@proctorlab/ui/components/label'
import { cn } from '@proctorlab/ui/lib/utils'
import { useQueryClient } from '@tanstack/react-query'
import { CameraIcon, CheckIcon, CircleAlertIcon, IdCardIcon, LoaderIcon, RotateCcwIcon, ScanEyeIcon } from 'lucide-react'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { openRealCamera, sharedDetectors, snapshot } from '../camera-proctoring'
import { useCheckIn, useSubmitCheckIn, type CheckIn } from '../queries'

/** Changes when the consent text changes; the API records which version the candidate accepted. */
export const CONSENT_VERSION = '2026-11'

type Step = 'consent' | 'selfie' | 'idCard' | 'calibration' | 'waiting'
const STEPS: { id: Step; label: string }[] = [
  { id: 'consent', label: 'Consent' },
  { id: 'selfie', label: 'Selfie' },
  { id: 'idCard', label: 'Student ID' },
  { id: 'calibration', label: 'Calibration' },
  { id: 'waiting', label: 'Approval' },
]

/**
 * The check-in before a Secure Client exam: consent, selfie, student ID photo and gaze calibration,
 * then a proctor approves (the exam time only starts then). After a rejection, the candidate takes
 * the photos again.
 */
export function CheckInFlow({ attemptId }: { attemptId: string }) {
  const queryClient = useQueryClient()
  const checkIn = useCheckIn(attemptId)
  const submit = useSubmitCheckIn(attemptId)
  const [step, setStep] = useState<Step>('consent')
  const [selfie, setSelfie] = useState<string>()
  const [idCard, setIdCard] = useState<string>()
  const [calibration, setCalibration] = useState<Calibration>()

  const current = checkIn.data
  // Coming back to a check-in already submitted (the Secure Client was restarted, or it was reviewed).
  useEffect(() => {
    if (current?.status === 'PENDING') setStep('waiting')
    if (current?.status === 'APPROVED') void queryClient.invalidateQueries({ queryKey: attemptKeys.attempt(attemptId) })
    if (current?.status === 'REJECTED') {
      setCalibration((known: Calibration | undefined) => known ?? (current.calibration as Calibration))
      setStep((now) => (now === 'waiting' || now === 'consent' ? 'selfie' : now))
    }
  }, [current, attemptId, queryClient])

  function send(calibrationToSend: Calibration, selfieId = selfie, idCardId = idCard) {
    if (!selfieId || !idCardId) return
    submit.mutate({ consentVersion: CONSENT_VERSION, selfieEvidenceId: selfieId, idCardEvidenceId: idCardId, calibration: calibrationToSend },
      { onSuccess: () => setStep('waiting') })
  }

  if (checkIn.isPending) return <LoaderIcon className="mx-auto mt-20 size-8 animate-spin text-muted-foreground" />
  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div className="space-y-2">
        <h1 className="text-2xl font-semibold">Check-in</h1>
        <ol className="flex flex-wrap gap-2 text-sm" aria-label="Check-in steps">
          {STEPS.map((s, i) => {
            const index = STEPS.findIndex((x) => x.id === step)
            return (
              <li key={s.id} className={cn('flex items-center gap-1.5 rounded-full border px-3 py-1',
                i === index && 'border-primary bg-primary/10 font-medium text-primary', i < index && 'text-muted-foreground')}>
                {i < index ? <CheckIcon className="size-3.5 text-success" /> : <span className="tabular-nums">{i + 1}</span>} {s.label}
              </li>
            )
          })}
        </ol>
      </div>

      {current?.status === 'REJECTED' && step !== 'waiting' && (
        <div role="alert" className="flex gap-3 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm">
          <CircleAlertIcon className="mt-0.5 size-4 shrink-0 text-destructive" />
          <p><span className="font-medium">Your check-in was not accepted:</span> {current.rejectReason} Please take the photos again.</p>
        </div>
      )}

      {step === 'consent' && <Consent onAccept={() => setStep('selfie')} />}
      {step === 'selfie' && (
        <PhotoStep key="selfie" purpose="SELFIE" icon={<CameraIcon />} title="Take a selfie"
          description="Look at the camera, with your whole face visible and well lit. No hat or sunglasses."
          onDone={(id) => { setSelfie(id); setStep('idCard') }} />
      )}
      {step === 'idCard' && (
        <PhotoStep key="idCard" purpose="ID_CARD" icon={<IdCardIcon />} title="Show your student ID"
          description="Hold your student ID card close to the camera, with your photo and name readable."
          onDone={(id) => {
            setIdCard(id)
            // After a rejection the calibration is kept: only the photos are taken again.
            if (calibration) send(calibration, selfie, id)
            else setStep('calibration')
          }} />
      )}
      {step === 'calibration' && (
        <CalibrationStep onDone={(result) => { setCalibration(result); send(result) }} />
      )}
      {step === 'waiting' && <Waiting checkIn={current ?? undefined} />}
      {submit.error && <ProblemMessage error={submit.error} />}
    </div>
  )
}

function Consent({ onAccept }: { onAccept: () => void }) {
  const [agreed, setAgreed] = useState(false)
  return (
    <Card>
      <CardHeader>
        <CardTitle>What ProctorLab checks, and what it keeps</CardTitle>
        <CardDescription>Please read this before your exam. Version {CONSENT_VERSION}.</CardDescription>
      </CardHeader>
      <CardContent className="space-y-4 text-sm">
        <section className="space-y-1.5">
          <h2 className="font-medium">During the exam, this computer is checked for</h2>
          <ul className="list-disc space-y-1 pl-5 text-muted-foreground">
            <li>the number of screens connected, and programs for chatting, remote access or recording;</li>
            <li>virtual machines, and whether the exam window keeps the focus;</li>
            <li>through the camera, analysed <strong>on this computer only</strong>: whether your face is visible, whether
              another person or a phone is in view, and where you look compared with your calibration.</li>
          </ul>
        </section>
        <section className="space-y-1.5">
          <h2 className="font-medium">What is kept</h2>
          <ul className="list-disc space-y-1 pl-5 text-muted-foreground">
            <li>No video and no sound are recorded or sent. The microphone is only checked before the exam.</li>
            <li>Your selfie and student ID photo, and one photo each time a problem is detected.</li>
            <li>The list of events, such as “phone detected at 10:32”.</li>
            <li>Photos are deleted automatically after 30 days.</li>
          </ul>
        </section>
        <section className="space-y-1.5">
          <h2 className="font-medium">Who sees it</h2>
          <p className="text-muted-foreground">
            The proctors and teachers of your institution. The software only flags what it notices: a person reviews
            every flag and decides.
          </p>
        </section>
        <Label className="flex items-start gap-3 rounded-lg border p-3 font-normal">
          <Checkbox id="consent" checked={agreed} onCheckedChange={(value) => setAgreed(value === true)} className="mt-0.5" />
          I have read this and agree to be proctored in this way for this exam.
        </Label>
        <Button disabled={!agreed} onClick={onAccept}>Continue</Button>
      </CardContent>
    </Card>
  )
}

/** A live camera image in a video element, and the stream behind it. */
function useCameraVideo() {
  const video = useRef<HTMLVideoElement>(null)
  const [error, setError] = useState<string>()
  const [ready, setReady] = useState(false)
  useEffect(() => {
    let stream: MediaStream | undefined
    let stopped = false
    void openRealCamera().then((media) => {
      if (stopped) return media.getTracks().forEach((track) => track.stop())
      stream = media
      if (video.current) {
        video.current.srcObject = media
        video.current.onloadeddata = () => setReady(true)
      }
    }, () => setError('The camera is not available. Connect it, close other programs using it, then try again.'))
    return () => {
      stopped = true
      stream?.getTracks().forEach((track) => track.stop())
    }
  }, [])
  return { video, error, ready }
}

function PhotoStep({ purpose, icon, title, description, onDone }: {
  purpose: 'SELFIE' | 'ID_CARD'; icon: ReactNode; title: string; description: string; onDone: (evidenceId: string) => void
}) {
  const { video, error, ready } = useCameraVideo()
  const [photo, setPhoto] = useState<{ bytes: Uint8Array; url: string }>()
  const [uploading, setUploading] = useState(false)
  const [uploadError, setUploadError] = useState<string>()

  async function take() {
    if (!video.current) return
    const bytes = await snapshot(video.current)
    setPhoto({ bytes, url: URL.createObjectURL(new Blob([bytes as BlobPart], { type: 'image/jpeg' })) })
  }

  async function use() {
    if (!photo) return
    setUploading(true)
    setUploadError(undefined)
    try {
      onDone(await window.proctorlab.uploadCheckInPhoto(purpose, photo.bytes))
    } catch (e) {
      setUploadError(e instanceof Error ? e.message.replace(/^Error invoking remote method '[^']+': (Error: )?/, '') : String(e))
      setUploading(false)
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2 [&_svg]:size-5">{icon} {title}</CardTitle>
        <CardDescription>{description}</CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        <div className="relative mx-auto aspect-video max-w-xl overflow-hidden rounded-lg bg-black">
          <video ref={video} autoPlay muted playsInline className={cn('size-full -scale-x-100 object-cover', photo && 'hidden')} />
          {photo && <img src={photo.url} alt="Your photo" className="size-full -scale-x-100 object-cover" />}
        </div>
        {error && <p className="text-sm text-destructive">{error}</p>}
        {uploadError && <p className="text-sm text-destructive">{uploadError}</p>}
        <div className="flex justify-center gap-3">
          {photo ? (
            <>
              <Button variant="outline" onClick={() => setPhoto(undefined)} disabled={uploading}><RotateCcwIcon /> Take it again</Button>
              <Button onClick={() => void use()} disabled={uploading}>{uploading ? <LoaderIcon className="animate-spin" /> : <CheckIcon />} Use this photo</Button>
            </>
          ) : (
            <Button onClick={() => void take()} disabled={!ready}><CameraIcon /> Take the photo</Button>
          )}
        </div>
      </CardContent>
    </Card>
  )
}

/** Where the dot appears, in percent of the window. */
const POSITIONS: Record<Target, { left: string; top: string }> = {
  CENTER: { left: '50%', top: '50%' },
  TOP_LEFT: { left: '6%', top: '8%' },
  TOP_RIGHT: { left: '94%', top: '8%' },
  BOTTOM_LEFT: { left: '6%', top: '92%' },
  BOTTOM_RIGHT: { left: '94%', top: '92%' },
}
/** At each dot: time to move the eyes there, then time to measure. */
const SETTLE_MS = 1200
const MEASURE_MS = 1200

function CalibrationStep({ onDone }: { onDone: (calibration: Calibration) => void }) {
  const { video, error, ready } = useCameraVideo()
  const [running, setRunning] = useState(false)
  const [target, setTarget] = useState<Target>()
  const [problem, setProblem] = useState<string>()

  async function run() {
    if (!video.current) return
    setRunning(true)
    setProblem(undefined)
    try {
      const detectors = await sharedDetectors()
      const points: Calibration['points'] = []
      for (const t of TARGETS) {
        setTarget(t)
        await wait(SETTLE_MS)
        const samples: GazeSample[] = []
        const end = performance.now() + MEASURE_MS
        while (performance.now() < end) {
          const { count, gaze } = detectors.faces(video.current, performance.now())
          if (count === 1 && gaze) samples.push(gaze)
          await wait(100)
        }
        if (samples.length < 4) throw new Error('We could not see your face. Sit in front of the camera, in good light, and start again.')
        points.push({ target: t, ...averageSample(samples) })
      }
      onDone({ points })
    } catch (e) {
      setProblem(e instanceof Error ? e.message : String(e))
      setRunning(false)
      setTarget(undefined)
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><ScanEyeIcon className="size-5" /> Calibration</CardTitle>
        <CardDescription>
          A dot appears at the centre of the screen, then in each corner. Look at it, turning your head naturally, until it
          moves. This tells ProctorLab where your screen is, so that only looking away from it is noticed.
        </CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        <video ref={video} autoPlay muted playsInline className="mx-auto h-32 -scale-x-100 rounded-lg bg-black" />
        {(error || problem) && <p className="text-sm text-destructive">{error ?? problem}</p>}
        <Button onClick={() => void run()} disabled={!ready || running}>Start the calibration</Button>
      </CardContent>
      {running && target && (
        <div className="fixed inset-0 z-50 bg-background" aria-live="polite">
          <p className="absolute inset-x-0 top-1/3 text-center text-sm text-muted-foreground">
            Look at the dot ({TARGETS.indexOf(target) + 1} of {TARGETS.length})
          </p>
          <span data-target={target} className="absolute size-6 -translate-x-1/2 -translate-y-1/2 animate-pulse rounded-full bg-primary ring-8 ring-primary/25"
            style={POSITIONS[target]} />
        </div>
      )}
    </Card>
  )
}

function Waiting({ checkIn }: { checkIn: CheckIn | undefined }) {
  return (
    <Card>
      <CardContent className="flex flex-col items-center gap-4 py-10 text-center">
        <LoaderIcon className="size-10 animate-spin text-primary" />
        <div className="space-y-1">
          <h2 className="text-xl font-semibold">A proctor is checking your photos</h2>
          <p className="text-sm text-muted-foreground">
            Stay in front of the camera. Your exam time starts when your check-in is approved.
          </p>
        </div>
        {checkIn && <p className="text-xs text-muted-foreground">Submitted at {new Date(checkIn.submittedAt).toLocaleTimeString()}</p>}
      </CardContent>
    </Card>
  )
}

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))
