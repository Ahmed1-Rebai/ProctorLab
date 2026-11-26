import { attemptKeys } from '@proctorlab/api-client'
import { averageSample, TARGETS, type Calibration, type GazeSample, type Target } from '@proctorlab/proctoring/gaze'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@proctorlab/ui/components/card'
import { Checkbox } from '@proctorlab/ui/components/checkbox'
import { Label } from '@proctorlab/ui/components/label'
import { cn } from '@proctorlab/ui/lib/utils'
import { useQueryClient } from '@tanstack/react-query'
import {
  CameraIcon, CheckIcon, CircleAlertIcon, CircleIcon, EyeIcon, IdCardIcon, LoaderIcon, RefreshCwIcon, RotateCcwIcon, ScanEyeIcon,
  ScanFaceIcon, SmartphoneIcon,
} from 'lucide-react'
import QRCode from 'qrcode'
import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { openRealCamera, sharedDetectors, snapshot } from '../camera-proctoring'
import {
  useCheckIn, useCheckInProgress, useDeskFace, usePairPhone, useSubmitCheckIn, type CheckIn, type CheckInProgress, type CheckView,
} from '../queries'

/** Changes when the consent text changes; the API records which version the candidate accepted. */
export const CONSENT_VERSION = '2026-12'

type Step = 'consent' | 'phone' | 'face' | 'selfie' | 'idCard' | 'calibration' | 'waiting'
/** With the phone (identity, document and room checked automatically), or the webcam alone (a proctor compares the photos). */
type Mode = 'phone' | 'webcam'
const STEPS: Record<Mode, { id: Step; label: string }[]> = {
  phone: [
    { id: 'consent', label: 'Consent' },
    { id: 'phone', label: 'Phone' },
    { id: 'face', label: 'Face' },
    { id: 'calibration', label: 'Calibration' },
    { id: 'waiting', label: 'Start' },
  ],
  webcam: [
    { id: 'consent', label: 'Consent' },
    { id: 'selfie', label: 'Selfie' },
    { id: 'idCard', label: 'Student ID' },
    { id: 'calibration', label: 'Calibration' },
    { id: 'waiting', label: 'Approval' },
  ],
}

/**
 * The check-in before a Secure Client exam: consent; then, on the candidate's phone, a live selfie, an identity document and
 * the room, followed here by the face at the computer; then the gaze calibration. The exam starts by itself when the exam
 * allows it and every check passed, otherwise when a proctor approves (the exam time only starts then). Without a phone,
 * the webcam takes a selfie and an ID photo, and a proctor always decides. After a rejection, the candidate starts again.
 */
export function CheckInFlow({ attemptId }: { attemptId: string }) {
  const queryClient = useQueryClient()
  const checkIn = useCheckIn(attemptId)
  const submit = useSubmitCheckIn(attemptId)
  const [mode, setMode] = useState<Mode>('phone')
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
      setStep((now) => (now === 'waiting' || now === 'consent' ? (mode === 'phone' ? 'phone' : 'selfie') : now))
    }
  }, [current, attemptId, queryClient, mode])

  function send(calibrationToSend: Calibration, selfieId = selfie, idCardId = idCard) {
    const photos = mode === 'webcam' ? { selfieEvidenceId: selfieId, idCardEvidenceId: idCardId } : {}
    if (mode === 'webcam' && (!selfieId || !idCardId)) return
    submit.mutate({ consentVersion: CONSENT_VERSION, ...photos, calibration: calibrationToSend },
      { onSuccess: () => setStep('waiting') })
  }

  /** After the photos: the calibration, unless it was kept from before a rejection. */
  function photosDone(selfieId?: string, idCardId?: string) {
    if (calibration) send(calibration, selfieId, idCardId)
    else setStep('calibration')
  }

  if (checkIn.isPending) return <LoaderIcon className="mx-auto mt-20 size-8 animate-spin text-muted-foreground" />
  const steps = STEPS[mode]
  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <div className="space-y-2">
        <h1 className="type-title">Check-in</h1>
        <ol className="flex flex-wrap gap-2 text-sm" aria-label="Check-in steps">
          {steps.map((s, i) => {
            const index = steps.findIndex((x) => x.id === step)
            return (
              <li key={s.id} aria-current={i === index ? 'step' : undefined}
                className={cn('flex h-8 items-center gap-1.5 rounded-full px-3',
                  i === index ? 'bg-primary font-medium text-primary-foreground' : 'bg-muted text-muted-foreground')}>
                {i < index ? <CheckIcon className="size-3.5 text-success" /> : <span className="tabular-nums">{i + 1}</span>} {s.label}
              </li>
            )
          })}
        </ol>
      </div>

      {current?.status === 'REJECTED' && step !== 'waiting' && (
        <div role="alert" className="flex gap-3 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm">
          <CircleAlertIcon className="mt-0.5 size-4 shrink-0 text-destructive" />
          <p><span className="font-medium">Your check-in was not accepted:</span> {current.rejectReason} Please check in again.</p>
        </div>
      )}

      {step === 'consent' && <Consent onAccept={() => setStep(mode === 'phone' ? 'phone' : 'selfie')} />}
      {step === 'phone' && (
        <PhoneStep attemptId={attemptId} onFinished={() => setStep('face')}
          onNoPhone={() => { setMode('webcam'); setStep('selfie') }} />
      )}
      {step === 'face' && <DeskFaceStep onDone={() => photosDone()} />}
      {step === 'selfie' && (
        <PhotoStep key="selfie" purpose="SELFIE" icon={<CameraIcon />} title="Take a selfie"
          description="Look at the camera, with your whole face visible and well lit. No hat or sunglasses."
          onDone={(id) => { setSelfie(id); setStep('idCard') }} />
      )}
      {step === 'idCard' && (
        <PhotoStep key="idCard" purpose="ID_CARD" icon={<IdCardIcon />} title="Show your student ID"
          description="Hold your student ID card close to the camera, with your photo and name readable."
          onDone={(id) => { setIdCard(id); photosDone(selfie, id) }} />
      )}
      {step === 'calibration' && (
        <CalibrationStep onDone={(result) => { setCalibration(result); send(result) }} />
      )}
      {step === 'waiting' && <Waiting checkIn={current ?? undefined} />}
      {submit.error && <ProblemMessage error={submit.error} />}
    </div>
  )
}

/** The QR code of a link, drawn from its modules (black on white, whatever the theme: phones read that best). */
function QrCode({ text, className }: { text: string; className?: string }) {
  const { size, path } = useMemo(() => {
    const { modules } = QRCode.create(text, { errorCorrectionLevel: 'M' })
    let d = ''
    for (let y = 0; y < modules.size; y++) {
      for (let x = 0; x < modules.size; x++) {
        if (modules.get(x, y)) d += `M${x} ${y}h1v1h-1z`
      }
    }
    return { size: modules.size, path: d }
  }, [text])
  return (
    <svg viewBox={`-3 -3 ${size + 6} ${size + 6}`} shapeRendering="crispEdges" role="img" aria-label="QR code of the check-in link" className={className}>
      <rect x="-3" y="-3" width={size + 6} height={size + 6} fill="#fff" />
      <path d={path} fill="#000" />
    </svg>
  )
}

/** The candidate's phone does the identity and room checks: a QR code and a code to open them, and their progress, live. */
function PhoneStep({ attemptId, onFinished, onNoPhone }: { attemptId: string; onFinished: () => void; onNoPhone: () => void }) {
  const pair = usePairPhone(attemptId)
  const progress = useCheckInProgress(attemptId, true)
  const [now, setNow] = useState(() => Date.now())
  const asked = useRef(false)
  const { mutate } = pair

  useEffect(() => {
    if (asked.current) return
    asked.current = true
    mutate()
  }, [mutate])
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])
  const state = progress.data
  useEffect(() => {
    if (state?.phoneFinished && state.ready) onFinished()
  }, [state, onFinished])

  const pairing = pair.data
  const left = pairing ? Math.max(0, new Date(pairing.expiresAt).getTime() - now) : 0
  const expired = Boolean(pairing) && left === 0 && !state?.paired
  const host = pairing ? new URL(pairing.url).host : ''

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><SmartphoneIcon className="size-5" /> Continue on your phone</CardTitle>
        <CardDescription>
          Your phone takes a live selfie, your identity document{state?.policy.roomScan ? ' and your room' : ''}. Each photo is
          checked at once, and this screen follows along.
        </CardDescription>
      </CardHeader>
      <CardContent className="grid gap-8 md:grid-cols-[auto_1fr]">
        <div className="flex flex-col items-center gap-3">
          <div className="relative rounded-xl border bg-white p-3 shadow-sheet">
            {pairing ? <QrCode text={pairing.url} className={cn('size-52', (expired || state?.paired) && 'opacity-15')} />
              : <div className="grid size-52 place-items-center"><LoaderIcon className="size-6 animate-spin text-muted-foreground" /></div>}
            {state?.paired && (
              <span className="absolute inset-0 grid place-items-center">
                <span className="flex items-center gap-2 rounded-full bg-success px-3 py-1.5 text-sm font-medium text-white shadow-sm">
                  <CheckIcon className="size-4" /> Phone connected
                </span>
              </span>
            )}
          </div>
          {pairing && (
            <div className="text-center">
              <p className="text-xs text-muted-foreground">or go to <span className="font-medium text-foreground">{host}/checkin</span> and type</p>
              <p className="mt-1 font-mono text-3xl font-semibold tracking-[0.2em]" aria-label={`Code ${pairing.code.split('').join(' ')}`}>{pairing.code}</p>
              {!state?.paired && (
                <p className="mt-1 text-xs text-muted-foreground tabular-nums">
                  {expired ? 'This code has expired.' : `Valid for ${Math.floor(left / 60000)}:${String(Math.floor(left / 1000) % 60).padStart(2, '0')}`}
                </p>
              )}
            </div>
          )}
          {(expired || pair.isError) && (
            <Button variant="outline" size="sm" onClick={() => mutate()}><RefreshCwIcon /> New code</Button>
          )}
          {pair.error && <ProblemMessage error={pair.error} />}
        </div>

        <div className="space-y-4">
          <ol className="space-y-2 text-sm">
            <li>1. Point your phone's camera at the code and open the link.</li>
            <li>2. Follow the steps on your phone. It tells you what to fix if a photo is refused.</li>
            <li>3. Put your phone away when it says so: this screen moves on by itself.</li>
          </ol>
          <PhoneProgress progress={state} />
          <Button variant="link" className="h-auto px-0 text-muted-foreground" onClick={onNoPhone}>
            I cannot use a phone: use this computer's camera instead
          </Button>
        </div>
      </CardContent>
    </Card>
  )
}

type RowState = 'waiting' | 'passed' | 'review' | 'failed'

/** The phone's checks as they come in. */
function PhoneProgress({ progress }: { progress: CheckInProgress | undefined }) {
  const of = (kind: CheckView['kind']): RowState => {
    const check = progress?.checks.find((c) => c.kind === kind)
    return !check ? 'waiting' : check.status === 'PASSED' ? 'passed' : check.status === 'REVIEW' ? 'review' : 'failed'
  }
  const rooms = progress?.required.filter((k) => k.startsWith('ROOM_')) ?? []
  const roomStates = rooms.map(of)
  const roomsDone = roomStates.filter((s) => s === 'passed' || s === 'review').length
  const rows: { label: string; state: RowState; detail?: string }[] = [
    { label: 'Phone connected', state: progress?.paired ? 'passed' : 'waiting' },
    { label: 'Live selfie', state: of('SELFIE') },
    { label: 'Identity document', state: of('DOCUMENT') },
    ...(progress?.policy.roomScan
      ? [{
          label: 'Room',
          state: (roomStates.includes('failed') ? 'failed' : roomsDone === rooms.length ? (roomStates.includes('review') ? 'review' : 'passed') : 'waiting') as RowState,
          detail: `${roomsDone} of ${rooms.length}`,
        }]
      : []),
    { label: 'Phone put away', state: progress?.phoneFinished ? 'passed' : 'waiting' },
  ]
  const icon: Record<RowState, ReactNode> = {
    waiting: <CircleIcon className="size-4 text-muted-foreground/50" />,
    passed: <CheckIcon className="size-4 text-success" />,
    review: <EyeIcon className="size-4 text-warning" />,
    failed: <CircleAlertIcon className="size-4 text-destructive" />,
  }
  const note: Record<RowState, string> = { waiting: '', passed: '', review: 'a proctor will look', failed: 'take it again on your phone' }
  return (
    <ul className="divide-y rounded-lg border" aria-live="polite" aria-label="Progress on your phone">
      {rows.map((row) => (
        <li key={row.label} data-state={row.state} className="flex items-center gap-3 px-4 py-2.5 text-sm">
          {icon[row.state]}
          <span className={cn(row.state === 'waiting' && 'text-muted-foreground')}>{row.label}</span>
          <span className="ml-auto text-xs text-muted-foreground">{note[row.state] || row.detail}</span>
        </li>
      ))}
    </ul>
  )
}

/** The person at the computer must be the one in the phone's selfie. */
function DeskFaceStep({ onDone }: { onDone: () => void }) {
  const { video, error, ready } = useCameraVideo()
  const check = useDeskFace()
  const result = check.data

  async function run() {
    if (!video.current) return
    check.mutate(await snapshot(video.current))
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><ScanFaceIcon className="size-5" /> Is it you at the computer?</CardTitle>
        <CardDescription>Look at the camera: your face is compared with the selfie you took on your phone.</CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        <div className="relative mx-auto aspect-video max-w-xl overflow-hidden rounded-lg bg-black">
          <video ref={video} autoPlay muted playsInline className="size-full -scale-x-100 object-cover" />
        </div>
        {error && <p className="text-sm text-destructive">{error}</p>}
        {check.error && <ProblemMessage error={check.error} />}
        {result && (
          <div role="status" className={cn('flex gap-3 rounded-lg border p-3 text-sm',
            result.status === 'PASSED' ? 'border-success/40 bg-success/10' : result.status === 'REVIEW' ? 'border-warning/50 bg-warning/10' : 'border-destructive/30 bg-destructive/5')}>
            {result.status === 'PASSED' ? <CheckIcon className="mt-0.5 size-4 shrink-0 text-success" />
              : result.status === 'REVIEW' ? <EyeIcon className="mt-0.5 size-4 shrink-0 text-warning" />
                : <CircleAlertIcon className="mt-0.5 size-4 shrink-0 text-destructive" />}
            <p>
              {result.status === 'PASSED' ? 'It is you.' : result.status === 'REVIEW' ? 'A proctor will compare your photos.' : 'Not recognised.'}
              {result.issues.filter((i) => i.status !== 'PASSED').map((i) => ` ${i.message}`)}
            </p>
          </div>
        )}
        <div className="flex justify-center gap-3">
          {result && result.status !== 'FAILED' ? (
            <Button onClick={onDone}><CheckIcon /> Continue</Button>
          ) : (
            <Button onClick={() => void run()} disabled={!ready || check.isPending}>
              {check.isPending ? <LoaderIcon className="animate-spin" /> : result ? <RotateCcwIcon /> : <ScanFaceIcon />}
              {result ? 'Try again' : 'Check my face'}
            </Button>
          )}
        </div>
      </CardContent>
    </Card>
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
            <li>Your check-in photos: a selfie, your identity document and, if the exam asks for it, your room, taken with
              your phone (or this computer's camera). ProctorLab's server compares the faces and looks for people, phones,
              screens and notes in the room.</li>
            <li>One photo each time a problem is detected during the exam.</li>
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
