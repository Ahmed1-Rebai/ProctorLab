import { ClockIcon, CodeXmlIcon, CheckIcon, FlaskConicalIcon, ScanFaceIcon, AwardIcon, SmartphoneIcon, type LucideIcon } from 'lucide-react'
import { useRef } from 'react'
import { Button } from '@proctorlab/ui/components/button'
import { formatCountdown } from '@proctorlab/ui/lib/format'
import { cn } from '@proctorlab/ui/lib/utils'
import { BrowserFrame, Snapshot } from './frames'
import { LiveBoard, PHONE_STEP, useSessionStep } from './LiveBoard'
import { useClock, useReducedMotion, usePointerTilt, useScrollOut } from './motion'

const FACTS: { icon: LucideIcon; text: string }[] = [
  { icon: CodeXmlIcon, text: 'An offline VS Code for each candidate, built from your project' },
  { icon: ScanFaceIcon, text: 'Identity, room and computer checked before the clock starts' },
  { icon: FlaskConicalIcon, text: 'Hidden tests grade the code when time is up' },
  { icon: AwardIcon, text: 'Certificates anyone can verify online' },
]

/** The exam's end, for the candidate's ticking timer: 1 h 24 min from when the page opened. */
const END = Date.now() + (84 * 60 + 9) * 1000

/**
 * The top of the page: what ProctorLab is, and the two sides of one exam facing each other in space, the candidate's screen
 * (a real screenshot) and the proctor's live dashboard (the real seat cards). When the camera sees a phone, the signal
 * crosses from one to the other. The screens straighten as the page scrolls on.
 */
export function Hero({ onSignUp }: { onSignUp: () => void }) {
  const reduced = useReducedMotion()
  const section = useScrollOut<HTMLElement>('--out', reduced)
  const stage = usePointerTilt<HTMLDivElement>(reduced)
  const watched = useRef<HTMLDivElement>(null)
  const step = useSessionStep(reduced, watched)
  const now = useClock(!reduced)
  const flagged = step >= PHONE_STEP

  return (
    <section ref={section} id="content" className="relative overflow-hidden bg-sidebar text-sidebar-foreground">
      <SeatingGrid />
      <div className="relative mx-auto max-w-6xl px-6 pt-14 sm:pt-20 lg:pt-24">
        <div className="max-w-3xl">
          <h1 className="text-[2.625rem] leading-[1.02] font-semibold tracking-[-0.04em] text-sidebar-accent-foreground sm:text-[3.5rem] lg:text-[4.25rem]">
            Coding exams in a real editor, watched as they happen.
          </h1>
          <p className="mt-6 max-w-2xl text-lg leading-relaxed text-sidebar-foreground sm:text-xl">
            Each candidate codes in their own offline VS Code. Their identity, room and computer are checked before the clock
            starts, a proctor sees every seat live, and hidden tests grade the work when time is up.
          </p>
          <div className="mt-9 flex flex-wrap items-center gap-3">
            <Button size="lg" onClick={onSignUp}
              className="h-12 bg-sidebar-primary px-6 text-base text-sidebar-primary-foreground shadow-[0_8px_30px_-8px_oklch(0.57_0.225_261.5/0.8)] hover:bg-sidebar-primary/90">
              Run your first session free
            </Button>
            <Button size="lg" variant="ghost" asChild
              className="h-12 px-5 text-base text-sidebar-accent-foreground ring-1 ring-sidebar-border hover:bg-sidebar-accent hover:text-sidebar-accent-foreground">
              <a href="#how">See a session, start to finish</a>
            </Button>
          </div>
          <p className="mt-4 text-sm text-sidebar-muted">Up to 30 candidates free, no card needed.</p>
        </div>
      </div>

      {/* Large screens: the two sides of the exam, in space. */}
      <div ref={stage} className="welcome-stage relative mx-auto mt-16 hidden max-w-[84rem] px-6 pb-28 lg:block">
        <div ref={watched} className="welcome-stage-inner relative grid grid-cols-[1.05fr_1fr] items-center gap-0">
          <figure className="welcome-plane welcome-plane-candidate relative" aria-label="The candidate's screen during an exam">
            <BrowserFrame title="Candidate: Data structures in Java">
              <Snapshot name="exam" eager alt="A candidate's exam: the time left, the questions answered so far, and one multiple-choice question." />
            </BrowserFrame>
            <div aria-hidden className="welcome-float absolute -top-5 right-8 flex items-center gap-2 rounded-xl bg-card px-4 py-2.5 font-mono text-xl font-medium tabular-nums text-card-foreground shadow-raised">
              <ClockIcon className="size-4.5 text-muted-foreground" /> {formatCountdown(END - now)}
            </div>
            <div aria-hidden className="welcome-float absolute bottom-10 -left-6 flex items-center gap-2.5 rounded-xl bg-card px-3.5 py-2.5 text-sm text-card-foreground shadow-raised">
              <span className="grid size-6 place-items-center rounded-full bg-success/12 text-success"><CheckIcon className="size-3.5" /></span>
              Answer saved
            </div>
          </figure>

          <figure className="welcome-plane welcome-plane-proctor relative -ml-10" aria-label="The proctor's live dashboard for the same exam">
            <BrowserFrame title="Proctor: live dashboard">
              <LiveBoard step={step} />
            </BrowserFrame>
            {flagged && (
              <div key={step === PHONE_STEP ? 'new' : 'kept'} role="status"
                className={cn('absolute -right-6 -bottom-10 w-80 rounded-xl bg-card p-4 text-card-foreground shadow-raised ring-1 ring-destructive/40',
                  step === PHONE_STEP ? 'welcome-rise' : 'welcome-float-far')}>
                <div className="flex gap-3">
                  <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-destructive/10 text-destructive"><SmartphoneIcon className="size-4.5" /></span>
                  <div className="min-w-0 space-y-1">
                    <p className="text-sm font-semibold">Phone, Omar Jaziri</p>
                    <p className="text-xs leading-relaxed text-muted-foreground">Seen by the camera in 2 of 3 frames. The photo is kept for review.</p>
                    <p className="flex gap-4 pt-1 text-xs font-medium"><span className="text-primary">Send a warning</span><span className="text-muted-foreground">Open the timeline</span></p>
                  </div>
                </div>
              </div>
            )}
          </figure>

          {/* The signal: from the candidate's computer to the proctor, in the second the phone is seen. */}
          {step === PHONE_STEP && !reduced && (
            <svg aria-hidden viewBox="0 0 100 40" preserveAspectRatio="none" className="pointer-events-none absolute inset-0 size-full" style={{ transform: 'translateZ(120px)' }}>
              <path d="M 34 52 C 46 30, 56 30, 70 26" pathLength={1} fill="none" stroke="var(--destructive)" strokeWidth={3}
                strokeLinecap="round" vectorEffect="non-scaling-stroke" className="welcome-signal" />
            </svg>
          )}
        </div>
      </div>

      {/* Smaller screens: the proctor's side only, flat. */}
      <div className="relative mx-auto mt-12 max-w-xl px-6 pb-16 lg:hidden">
        <BrowserFrame title="Proctor: live dashboard">
          <LiveBoard step={step} compact />
        </BrowserFrame>
      </div>

      <div className="relative border-t border-sidebar-border">
        <ul className="mx-auto grid max-w-6xl px-6 sm:grid-cols-2 lg:grid-cols-4">
          {FACTS.map(({ icon: Icon, text }) => (
            <li key={text} className="flex items-start gap-3 py-6 lg:pr-6">
              <Icon className="mt-0.5 size-5 shrink-0 text-sidebar-primary" aria-hidden />
              <span className="text-[0.9375rem] leading-snug text-sidebar-accent-foreground">{text}</span>
            </li>
          ))}
        </ul>
      </div>
    </section>
  )
}

/** The exam room from above: a faint grid of desks, brightest behind the stage. */
function SeatingGrid() {
  return (
    <>
      <div aria-hidden className="pointer-events-none absolute inset-0 opacity-[0.08]"
        style={{
          backgroundImage: 'linear-gradient(to right, white 1px, transparent 1px), linear-gradient(to bottom, white 1px, transparent 1px)',
          backgroundSize: '64px 64px',
          maskImage: 'radial-gradient(ellipse 80% 60% at 60% 70%, black, transparent)',
        }} />
      <div aria-hidden className="pointer-events-none absolute inset-x-0 bottom-0 h-[60%] bg-[radial-gradient(ellipse_60%_55%_at_55%_70%,oklch(0.57_0.225_261.5/0.28),transparent_70%)]" />
    </>
  )
}
