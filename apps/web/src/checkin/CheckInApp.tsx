import { CircleCheckIcon, IdCardIcon, LaptopIcon, LockIcon, ScanFaceIcon, ShieldCheckIcon, SmartphoneIcon, HouseIcon } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Input } from '@proctorlab/ui/components/input'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { cn } from '@proctorlab/ui/lib/utils'
import { fetchState, finishOnPhone, forgetToken, hasToken, isDone, openCheckIn, type MobileState, type Progress } from './api'
import { DocumentStep } from './DocumentStep'
import { RoomStep } from './RoomStep'
import { SelfieStep } from './SelfieStep'
import { MainButton, Shell } from './ui'

type Step = 'selfie' | 'document' | 'room'

function stepsOf(progress: Progress): Step[] {
  return progress.policy.roomScan ? ['selfie', 'document', 'room'] : ['selfie', 'document']
}

function nextStep(progress: Progress): Step | undefined {
  if (!isDone(progress, 'SELFIE')) return 'selfie'
  if (!isDone(progress, 'DOCUMENT')) return 'document'
  if (progress.required.some((k) => k.startsWith('ROOM_') && !isDone(progress, k))) return 'room'
  return undefined
}

const STEP_LABELS: Record<Step, string> = { selfie: 'Selfie', document: 'Document', room: 'Room' }

/**
 * The check-in on the candidate's phone, opened from the QR code on the computer (/checkin/<secret>) or with the code
 * typed at /checkin. No sign-in: the code is the key, and the token it gives only opens this check-in.
 */
export function CheckInApp() {
  const [state, setState] = useState<MobileState>()
  const [screen, setScreen] = useState<'opening' | 'code' | 'welcome' | 'steps' | 'finishing' | 'done'>('opening')
  const [error, setError] = useState<unknown>()
  const started = useRef(false)

  async function load(): Promise<MobileState | undefined> {
    try {
      const loaded = await fetchState()
      setState(loaded)
      return loaded
    } catch (e) {
      forgetToken()
      setError(e)
      setScreen('code')
      return undefined
    }
  }

  useEffect(() => {
    if (started.current) return
    started.current = true
    const secret = window.location.pathname.match(/^\/checkin\/([^/]+)/)?.[1]
    // The secret works once: keep it out of the address bar and the history.
    if (secret) window.history.replaceState(null, '', '/checkin')
    const opening = secret ? openCheckIn({ token: decodeURIComponent(secret) }) : Promise.resolve()
    opening
      .then(async () => {
        if (!secret && !hasToken()) {
          setScreen('code')
          return
        }
        const loaded = await load()
        if (loaded) setScreen(loaded.progress.phoneFinished ? 'done' : 'welcome')
      })
      .catch((e) => {
        setError(e)
        setScreen('code')
      })
  }, [])

  /** After a step: the next one, or the end of the phone's part. */
  async function advance() {
    const loaded = await load()
    if (!loaded) return
    if (nextStep(loaded.progress)) {
      setScreen('steps')
      return
    }
    setScreen('finishing')
    try {
      setState(await finishOnPhone())
      setScreen('done')
    } catch (e) {
      setError(e)
      setScreen('steps')
    }
  }

  if (screen === 'opening') {
    return (
      <Shell>
        <div className="mt-10 space-y-3"><Skeleton className="h-8 w-2/3" /><Skeleton className="h-40 w-full rounded-2xl" /></div>
      </Shell>
    )
  }
  if (screen === 'code' || !state) {
    return <CodeEntry error={error} onOpened={async () => {
      setError(undefined)
      const loaded = await load()
      if (loaded) setScreen(loaded.progress.phoneFinished ? 'done' : 'welcome')
    }} />
  }

  const progress = state.progress
  const steps = stepsOf(progress)
  const labels = steps.map((s) => STEP_LABELS[s])
  if (screen === 'welcome') {
    return <Welcome state={state} onStart={() => (nextStep(progress) ? setScreen('steps') : advance())} />
  }
  if (screen === 'done' || screen === 'finishing') {
    return <Done state={state} finishing={screen === 'finishing'} />
  }

  const step = nextStep(progress) ?? steps[steps.length - 1]
  const common = { exam: state.examTitle, steps: labels, step: steps.indexOf(step), onDone: advance }
  return (
    <>
      {error !== undefined && <div className="fixed inset-x-4 top-4 z-50"><ProblemMessage error={error} /></div>}
      {step === 'selfie' && <SelfieStep key="selfie" {...common} />}
      {step === 'document' && <DocumentStep key="document" {...common} />}
      {step === 'room' && <RoomStep key="room" {...common} progress={progress} />}
    </>
  )
}

/** The code shown on the computer, for a phone that did not scan the QR code. */
function CodeEntry({ error, onOpened }: { error: unknown; onOpened: () => void }) {
  const [code, setCode] = useState('')
  const [busy, setBusy] = useState(false)
  const [failure, setFailure] = useState<unknown>(error)
  const clean = code.toUpperCase().replace(/[^0-9A-Z]/g, '').slice(0, 8)
  const shown = clean.length > 4 ? `${clean.slice(0, 4)}-${clean.slice(4)}` : clean

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    setBusy(true)
    setFailure(undefined)
    try {
      await openCheckIn({ code: clean })
      onOpened()
    } catch (err) {
      setFailure(err)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Shell>
      <form id="code" onSubmit={submit} className="mt-10 flex flex-1 flex-col">
        <span className="grid size-12 place-items-center rounded-2xl bg-primary/10 text-primary"><SmartphoneIcon className="size-6" /></span>
        <h1 className="mt-5 text-2xl font-semibold tracking-tight">Check in with your phone</h1>
        <p className="mt-2 text-muted-foreground">
          Type the code shown on your computer, in the ProctorLab Secure Client. Or scan its QR code with your camera.
        </p>
        <label htmlFor="checkin-code" className="mt-8 text-sm font-medium">Check-in code</label>
        <Input
          id="checkin-code"
          value={shown}
          onChange={(e) => setCode(e.target.value)}
          autoComplete="one-time-code"
          autoCapitalize="characters"
          autoCorrect="off"
          spellCheck={false}
          inputMode="text"
          placeholder="XXXX-XXXX"
          aria-describedby="code-help"
          className="mt-2 h-14 text-center font-mono text-2xl tracking-[0.25em] uppercase"
        />
        <p id="code-help" className="mt-2 text-xs text-muted-foreground">8 letters and digits. It works for 15 minutes, on one phone.</p>
        {failure !== undefined && <div className="mt-4"><ProblemMessage error={failure} /></div>}
      </form>
      <div className="pb-[max(1rem,env(safe-area-inset-bottom))]">
        <MainButton type="submit" form="code" disabled={clean.length !== 8 || busy}>{busy ? 'Opening…' : 'Continue'}</MainButton>
      </div>
    </Shell>
  )
}

/** Who is checking in for what, what will happen, and what happens to the photos. */
function Welcome({ state, onStart }: { state: MobileState; onStart: () => void }) {
  const { progress } = state
  const started = progress.checks.length > 0
  const items = [
    { icon: ScanFaceIcon, title: 'A live selfie', text: 'Look at the camera, then turn your head when asked.' },
    { icon: IdCardIcon, title: 'Your identity document', text: 'ID card, passport, student card or driving licence: the side with your photo.' },
    ...(progress.policy.roomScan
      ? [{ icon: HouseIcon, title: 'Your room', text: 'The four walls and your desk, one photo each.' }]
      : []),
  ]
  return (
    <Shell exam={state.examTitle} footer={<MainButton onClick={onStart}>{started ? 'Continue where you left off' : 'Start'}</MainButton>}>
      <h1 className="mt-8 text-2xl font-semibold tracking-tight">Hello {state.candidateName}</h1>
      <p className="mt-2 text-muted-foreground">
        Before <span className="font-medium text-foreground">{state.examTitle}</span> starts, show us it is you and that your room is ready.
        It takes about three minutes.
      </p>
      <ol className="mt-6 space-y-3">
        {items.map(({ icon: Icon, title, text }, i) => {
          const done = [isDone(progress, 'SELFIE'), isDone(progress, 'DOCUMENT'), progress.required.filter((k) => k.startsWith('ROOM_')).every((k) => isDone(progress, k))][i]
          return (
            <li key={title} className="flex gap-3 rounded-2xl border bg-card p-4 shadow-sheet">
              <span className={cn('grid size-10 shrink-0 place-items-center rounded-xl', done ? 'bg-success/15 text-success' : 'bg-accent text-primary')}>
                {done ? <CircleCheckIcon className="size-5" /> : <Icon className="size-5" />}
              </span>
              <div>
                <p className="font-medium">{title}</p>
                <p className="text-sm text-muted-foreground">{text}</p>
              </div>
            </li>
          )
        })}
      </ol>
      <div className="mt-6 flex gap-3 rounded-2xl bg-muted/60 p-4 text-sm text-muted-foreground">
        <LockIcon className="mt-0.5 size-4 shrink-0" />
        <p>
          The photos are checked automatically, then seen only by your exam's teachers and proctors, and deleted after 30 days.
          The phone takes no photo without you pressing a button or following a prompt.
        </p>
      </div>
    </Shell>
  )
}

/** The phone's part is over: put it away and continue on the computer. */
function Done({ state, finishing }: { state: MobileState; finishing: boolean }) {
  const review = state.progress.checks.filter((c) => c.status === 'REVIEW').length
  return (
    <Shell exam={state.examTitle}>
      <div className="mt-12 flex flex-col items-center text-center">
        <span className="grid size-16 place-items-center rounded-full bg-success/15 text-success animate-in zoom-in-50 duration-500">
          {finishing ? <ShieldCheckIcon className="size-8" /> : <CircleCheckIcon className="size-8" />}
        </span>
        <h1 className="mt-5 text-2xl font-semibold tracking-tight">{finishing ? 'Finishing…' : 'Done on your phone'}</h1>
        <p className="mt-2 max-w-xs text-muted-foreground">
          {review > 0
            ? `A proctor will look at ${review === 1 ? 'one photo' : `${review} photos`} before your exam starts.`
            : 'Every check passed.'}
        </p>
      </div>
      <ol className="mt-8 space-y-3">
        <li className="flex gap-3 rounded-2xl border bg-card p-4 shadow-sheet">
          <SmartphoneIcon className="mt-0.5 size-5 shrink-0 text-primary" />
          <p><span className="font-medium">Lock your phone</span> and put it face down, out of reach, behind you.</p>
        </li>
        <li className="flex gap-3 rounded-2xl border bg-card p-4 shadow-sheet">
          <LaptopIcon className="mt-0.5 size-5 shrink-0 text-primary" />
          <p><span className="font-medium">Go back to your computer.</span> It continues by itself: look at its camera, then follow the dots.</p>
        </li>
      </ol>
    </Shell>
  )
}
