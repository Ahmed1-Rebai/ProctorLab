import {
  ArrowRightIcon,
  AwardIcon,
  BadgeCheckIcon,
  BoxesIcon,
  CameraIcon,
  CheckCircle2Icon,
  CheckIcon,
  ClockIcon,
  CopyIcon,
  CpuIcon,
  type LucideIcon,
  MonitorIcon,
  QrCodeIcon,
  ScanFaceIcon,
  ShieldCheckIcon,
  SmartphoneIcon,
  SparklesIcon,
  TerminalIcon,
  UsersIcon,
  VideoIcon,
} from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Logo } from '@proctorlab/ui/brand/Logo'
import { Button } from '@proctorlab/ui/components/button'
import { ThemeToggle } from '@proctorlab/ui/components/ThemeToggle'
import { useTheme } from '@proctorlab/ui/lib/color-scheme'
import { cn } from '@proctorlab/ui/lib/utils'

/**
 * The public welcome page: what a visitor who is not signed in sees at "/". It explains what ProctorLab does, shows a
 * session as a proctor sees it, and leads to sign-in, sign-up and the prices.
 */
export function WelcomePage({ onSignIn, onSignUp }: { onSignIn: () => void; onSignUp: () => void }) {
  const { dark } = useTheme()
  const [isScrolled, setIsScrolled] = useState(false)

  useEffect(() => {
    function handleScroll() {
      setIsScrolled(window.scrollY > 20)
    }
    handleScroll()
    window.addEventListener('scroll', handleScroll, { passive: true })
    return () => window.removeEventListener('scroll', handleScroll)
  }, [])

  const isDark = dark

  return (
    <div className="min-h-svh bg-background text-foreground">
      <a
        href="#content"
        className="sr-only focus-visible:not-sr-only focus-visible:fixed focus-visible:top-3 focus-visible:left-3 focus-visible:z-[60] focus-visible:rounded-md focus-visible:bg-primary focus-visible:px-3 focus-visible:py-2 focus-visible:text-primary-foreground focus-visible:shadow-md"
      >
        Skip to content
      </a>

      {/* Sticky, blur-enhanced top navbar that stays cleanly pinned when scrolling */}
      <header
        className={cn(
          'sticky top-0 z-50 w-full transition-all duration-200',
          isScrolled
            ? 'border-b border-border/50 bg-background/85 text-foreground shadow-xs backdrop-blur-md'
            : 'border-b border-sidebar-border/30 bg-sidebar/95 text-sidebar-foreground backdrop-blur-md',
        )}
      >
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between gap-4 px-6">
          <a
            href="/"
            aria-label="ProctorLab home"
            className="rounded-md focus-visible:outline-2 focus-visible:outline-primary"
          >
            <Logo onDark={!isScrolled || isDark} className="h-8" />
          </a>
          <nav aria-label="Public" className="flex items-center gap-1 sm:gap-2">
            <a
              href="#how"
              className={cn(
                'hidden rounded-md px-3 py-2 text-sm transition-colors sm:inline-block',
                isScrolled
                  ? 'text-muted-foreground hover:text-foreground'
                  : 'text-sidebar-muted hover:text-sidebar-accent-foreground',
              )}
            >
              How it works
            </a>
            <a
              href="/pricing"
              className={cn(
                'hidden rounded-md px-3 py-2 text-sm transition-colors sm:inline-block',
                isScrolled
                  ? 'text-muted-foreground hover:text-foreground'
                  : 'text-sidebar-muted hover:text-sidebar-accent-foreground',
              )}
            >
              Pricing
            </a>
            <ThemeToggle onDark={!isScrolled || isDark} />
            <Button
              variant="ghost"
              onClick={onSignIn}
              className={cn(
                'text-sm',
                isScrolled
                  ? 'text-foreground hover:bg-muted'
                  : 'text-sidebar-accent-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground',
              )}
            >
              Sign in
            </Button>
            <Button
              onClick={onSignUp}
              className={cn(
                'hidden sm:inline-flex text-sm',
                isScrolled
                  ? 'bg-primary text-primary-foreground hover:bg-primary/90'
                  : 'bg-sidebar-primary text-sidebar-primary-foreground hover:bg-sidebar-primary/90',
              )}
            >
              Create an account
            </Button>
          </nav>
        </div>
      </header>

      {/* The navy band: the same strong surface as the app's sidebar. */}
      <div className="relative overflow-hidden bg-sidebar text-sidebar-foreground">
        <GridBackdrop />

        <section id="content" className="relative mx-auto grid max-w-6xl items-center gap-12 px-6 pt-10 pb-28 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.05fr)] lg:pt-16 lg:pb-32">
          <div className="max-w-xl space-y-7">
            <h1 className="text-[2.5rem] leading-[1.05] font-semibold tracking-[-0.035em] text-sidebar-accent-foreground sm:text-[3.25rem]">
              Coding exams in a real editor, watched as they happen.
            </h1>
            <p className="max-w-[34rem] text-lg leading-relaxed text-sidebar-foreground">
              Each candidate gets their own offline VS Code built from your project. Their identity, room and computer are
              checked before the clock starts, and hidden tests grade the work when it stops.
            </p>
            <div className="flex flex-wrap gap-3">
              <Button size="lg" onClick={onSignUp} className="h-11 bg-sidebar-primary px-5 text-[0.9375rem] text-sidebar-primary-foreground hover:bg-sidebar-primary/90">
                Create an account
              </Button>
              <Button size="lg" variant="outline" asChild
                className="h-11 border-sidebar-border bg-transparent px-5 text-[0.9375rem] text-sidebar-accent-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground">
                <a href="/pricing">See the pricing</a>
              </Button>
            </div>
            <p className="text-sm text-sidebar-muted">Your first session is free, up to 30 candidates.</p>
          </div>

          <LiveSession />
        </section>

        {/* Ambient horizon transition line connecting navy hero to the page body */}
        <div className="relative h-px w-full bg-gradient-to-r from-transparent via-primary/50 to-transparent">
          <div className="absolute left-1/2 -top-6 -translate-x-1/2 h-14 w-3/4 max-w-3xl bg-primary/20 blur-2xl pointer-events-none rounded-full" />
        </div>
      </div>

      <main className="relative bg-[radial-gradient(ellipse_80%_40%_at_50%_0%,rgba(10,94,248,0.06),transparent_70%)]">
        <HowItWorks />
        <ComputerChecks />
        <Audiences />
        <FinalCall onSignIn={onSignIn} onSignUp={onSignUp} />
      </main>

      <footer className="border-t">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-4 px-6 py-8 text-sm text-muted-foreground">
          <Logo className="h-6" />
          <nav aria-label="Footer" className="flex flex-wrap gap-x-6 gap-y-2">
            <a href="/pricing" className="hover:text-foreground">Pricing</a>
            <a href="/verify" className="hover:text-foreground">Verify a certificate</a>
            <button type="button" onClick={onSignIn} className="hover:text-foreground">Sign in</button>
          </nav>
        </div>
      </footer>
    </div>
  )
}

/** A faint seating grid behind the hero: the exam room, not decoration for its own sake. */
function GridBackdrop() {
  return (
    <div aria-hidden className="pointer-events-none absolute inset-0 opacity-[0.07]"
      style={{
        backgroundImage: 'linear-gradient(to right, white 1px, transparent 1px), linear-gradient(to bottom, white 1px, transparent 1px)',
        backgroundSize: '56px 56px',
        maskImage: 'radial-gradient(ellipse 70% 80% at 75% 45%, black, transparent)',
      }} />
  )
}

// ── The hero: a session as the proctor sees it ────────────────────────────

type SeatState = 'ok' | 'checking' | 'watch' | 'flag'

const SEATS: { initials: string; state: SeatState }[] = [
  { initials: 'AB', state: 'ok' }, { initials: 'SM', state: 'ok' }, { initials: 'YK', state: 'checking' }, { initials: 'NH', state: 'ok' },
  { initials: 'RT', state: 'ok' }, { initials: 'LF', state: 'watch' }, { initials: 'OM', state: 'ok' }, { initials: 'IB', state: 'ok' },
  { initials: 'HC', state: 'ok' }, { initials: 'MJ', state: 'ok' }, { initials: 'EG', state: 'ok' }, { initials: 'KD', state: 'ok' },
]

/** The seat that gets flagged a moment after the page opens. */
const FLAGGED = 9

const SEAT_STYLE: Record<SeatState, { ring: string; dot: string; label: string }> = {
  ok: { ring: 'border-white/10', dot: 'bg-success', label: 'Writing code' },
  checking: { ring: 'border-white/10', dot: 'bg-sidebar-muted', label: 'Checking in' },
  watch: { ring: 'border-warning/50', dot: 'bg-warning', label: 'Looked away' },
  flag: { ring: 'border-destructive bg-destructive/15', dot: 'bg-destructive', label: 'Phone detected' },
}

function useReducedMotion() {
  const [reduced] = useState(() => typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches)
  return reduced
}

function LiveSession() {
  const reduced = useReducedMotion()
  const [flagged, setFlagged] = useState(reduced)

  // One orchestrated moment: a seat turns red and its alert arrives, as it would on the live dashboard.
  useEffect(() => {
    if (reduced) return
    const timer = setTimeout(() => setFlagged(true), 2200)
    return () => clearTimeout(timer)
  }, [reduced])

  const seats = SEATS.map((seat, i) => (i === FLAGGED && flagged ? { ...seat, state: 'flag' as const } : seat))
  const counts = { live: seats.filter((s) => s.state !== 'checking').length, flags: seats.filter((s) => s.state === 'flag').length }

  return (
    <figure className="relative" aria-label="Example of a live session on the proctor's dashboard">
      {/* Ambient luminous glow behind console */}
      <div className="absolute -inset-2 -z-10 rounded-3xl bg-gradient-to-tr from-primary/30 via-indigo-500/10 to-transparent blur-2xl opacity-60" />
      <div className="rounded-2xl border border-sidebar-border bg-sidebar-accent/60 p-4 shadow-2xl shadow-black/30 backdrop-blur-sm sm:p-5">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-sidebar-border pb-4">
          <div>
            <p className="text-sm font-medium text-sidebar-accent-foreground">Spring Boot API, final exam</p>
            <p className="text-xs text-sidebar-muted">Room B12, 1 h 24 min left</p>
          </div>
          <div className="flex items-center gap-2 text-xs">
            <span className="inline-flex items-center gap-1.5 rounded-full bg-success/15 px-2.5 py-1 text-success">
              <span className="relative flex size-1.5">
                <span className="absolute inline-flex size-full animate-ping rounded-full bg-success opacity-60 motion-reduce:hidden" />
                <span className="relative inline-flex size-1.5 rounded-full bg-success" />
              </span>
              Live
            </span>
            <span className="rounded-full bg-white/5 px-2.5 py-1 text-sidebar-foreground tabular-nums">{counts.live} of {seats.length} writing</span>
          </div>
        </div>

        <ol className="grid grid-cols-3 gap-2 pt-4 sm:grid-cols-4" aria-label="Seats">
          {seats.map((seat, i) => {
            const style = SEAT_STYLE[seat.state]
            return (
              <li key={seat.initials}
                className={cn('rounded-lg border bg-white/[0.03] p-2.5 transition-colors duration-500', style.ring)}>
                <div className="flex items-center justify-between">
                  <span className="grid size-7 place-items-center rounded-md bg-white/10 text-[0.6875rem] font-semibold text-sidebar-accent-foreground">
                    {seat.initials}
                  </span>
                  <span className={cn('size-2 rounded-full', style.dot)} />
                </div>
                <p className={cn('mt-2 truncate text-[0.6875rem]', seat.state === 'flag' ? 'font-medium text-sidebar-accent-foreground' : 'text-sidebar-muted')}>
                  {style.label}
                </p>
                <span className="sr-only">Seat {i + 1}</span>
              </li>
            )
          })}
        </ol>
      </div>

      {/* The alert, as it reaches the proctor within seconds. */}
      <div role="status" aria-live="polite"
        className={cn(
          'absolute top-[calc(100%-1.25rem)] left-4 right-4 rounded-xl border border-destructive/40 bg-card p-3.5 text-card-foreground shadow-2xl shadow-destructive/20 transition-all duration-500 ease-out sm:left-auto sm:-right-4 sm:w-80 motion-reduce:transition-none',
          flagged ? 'translate-y-0 opacity-100 scale-100 ring-1 ring-destructive/30' : 'pointer-events-none translate-y-3 opacity-0 scale-95',
        )}>
        {flagged && (
          <div className="flex gap-3">
            <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-destructive/10 text-destructive">
              <SmartphoneIcon className="size-4.5" />
            </span>
            <div className="min-w-0 space-y-0.5">
              <p className="text-sm font-medium">Phone detected, seat MJ</p>
              <p className="text-xs leading-relaxed text-muted-foreground">Seen by the camera in 2 of 3 frames. Photo saved for review.</p>
              <div className="flex gap-3 pt-1.5 text-xs font-medium">
                <span className="text-primary">Warn</span>
                <span className="text-muted-foreground">Open the timeline</span>
              </div>
            </div>
          </div>
        )}
      </div>
    </figure>
  )
}

// ── How a session runs (interactive step sequence with live dynamic showcase) ──

type StepItem = {
  tag: string
  icon: LucideIcon
  title: string
  shortText: string
  description: string
}

const STEPS: StepItem[] = [
  {
    tag: 'Docker Workspace',
    icon: BoxesIcon,
    title: 'Build the environment',
    shortText: 'Your starter project and dependencies baked offline.',
    description: 'Pick Java, Python, Node or C++. Your starter project and dependencies are compiled into an offline container image with zero internet access.',
  },
  {
    tag: 'Session & Roster',
    icon: UsersIcon,
    title: 'Schedule and invite',
    shortText: 'Set timing, import CSV, dispatch access codes.',
    description: 'Schedule the exam window, import candidates from CSV, and pre-warm execution sandboxes so workspaces open instantaneously.',
  },
  {
    tag: 'Biometric Pairing',
    icon: ScanFaceIcon,
    title: 'Check in',
    shortText: 'Phone selfie & ID match, 360° room sweep, gaze baseline.',
    description: 'Candidates scan a QR code with their phone for live ID matching and room checks, followed by 5-point gaze calibration on the desktop client.',
  },
  {
    tag: 'Live Telemetry',
    icon: VideoIcon,
    title: 'Watch the session',
    shortText: 'Realtime seating grid, signed event stream, warnings.',
    description: 'Seats update colour in real time as HMAC-signed telemetry arrives. Warn candidates, review flagged photo evidence, or pause attempts with one click.',
  },
  {
    tag: 'Instant Grading',
    icon: BadgeCheckIcon,
    title: 'Grade and certify',
    shortText: 'Hidden tests run at deadline, verifiable certificate issued.',
    description: 'Hidden unit tests run in a clean sandbox right after the deadline. Passing candidates automatically receive a verifiable digital credential.',
  },
]

function HowItWorks() {
  const [activeStep, setActiveStep] = useState(0)
  const [copiedCode, setCopiedCode] = useState(false)
  const [selectedLanguage, setSelectedLanguage] = useState<'java' | 'python' | 'node' | 'cpp'>('java')
  const [selectedSeat, setSelectedSeat] = useState<string>('AB')
  const [verifiedSeal, setVerifiedSeal] = useState(false)

  const trackRef = useRef<HTMLDivElement>(null)
  const isClickingRef = useRef(false)
  const clickTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null)
  const cardRefs = useRef<(HTMLButtonElement | null)[]>([])

  // Scroll-driven auto switch: as user scrolls down or up, compute track scroll progress
  useEffect(() => {
    let rafId: number

    function updateStepFromScroll() {
      if (isClickingRef.current || !trackRef.current) return
      const rect = trackRef.current.getBoundingClientRect()
      const topOffset = 70 // sticky offset under 64px header
      const scrollableDistance = trackRef.current.offsetHeight - window.innerHeight
      if (scrollableDistance <= 0) return

      const scrolled = topOffset - rect.top
      const progress = Math.min(1, Math.max(0, scrolled / scrollableDistance))
      const targetStep = Math.min(STEPS.length - 1, Math.max(0, Math.floor(progress * STEPS.length)))
      setActiveStep(targetStep)
    }

    function handleScroll() {
      cancelAnimationFrame(rafId)
      rafId = requestAnimationFrame(updateStepFromScroll)
    }

    window.addEventListener('scroll', handleScroll, { passive: true })
    updateStepFromScroll()

    return () => {
      window.removeEventListener('scroll', handleScroll)
      cancelAnimationFrame(rafId)
      if (clickTimerRef.current) clearTimeout(clickTimerRef.current)
    }
  }, [])

  // Auto-scroll active card into view in horizontal mobile mode
  useEffect(() => {
    cardRefs.current[activeStep]?.scrollIntoView({
      behavior: 'smooth',
      inline: 'center',
      block: 'nearest',
    })
  }, [activeStep])

  function handleStepClick(index: number) {
    setActiveStep(index)
    if (!trackRef.current) return

    isClickingRef.current = true
    if (clickTimerRef.current) clearTimeout(clickTimerRef.current)

    const rect = trackRef.current.getBoundingClientRect()
    const topOffset = 70
    const scrollableDistance = trackRef.current.offsetHeight - window.innerHeight
    if (scrollableDistance > 0) {
      const stepProgress = (index + 0.5) / STEPS.length
      const targetScrollY = window.scrollY + rect.top - topOffset + stepProgress * scrollableDistance
      window.scrollTo({
        top: targetScrollY,
        behavior: 'smooth',
      })
    }

    clickTimerRef.current = setTimeout(() => {
      isClickingRef.current = false
    }, 700)
  }

  function handleCopyCode() {
    navigator.clipboard?.writeText('PL-9284')
    setCopiedCode(true)
    setTimeout(() => setCopiedCode(false), 2000)
  }

  return (
    <section id="how" className="relative scroll-mt-20">
      {/* Scroll track with 250vh height enables natural auto-switch as user scrolls down or up */}
      <div ref={trackRef} className="relative h-[250vh]">
        <div className="sticky top-16 flex min-h-[calc(100vh-4rem)] flex-col justify-start pt-3 pb-8 sm:justify-center sm:py-6 max-w-6xl mx-auto px-6">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
            <div className="max-w-2xl space-y-2">
              <div className="inline-flex items-center gap-1.5 rounded-full border border-primary/20 bg-primary/5 px-3 py-1 text-xs font-semibold text-primary">
                <SparklesIcon className="size-3.5" />
                Interactive workflow preview
              </div>
              <h2 className="text-2xl leading-tight font-semibold tracking-[-0.025em] sm:text-3xl lg:text-4xl">
                From a starter project to a graded certificate
              </h2>
              <p className="text-xs text-muted-foreground sm:text-sm lg:text-base">
                Everything a coding exam needs, in the order you use it. Scroll down or select a phase to inspect how it works.
              </p>
            </div>

            {/* Scroll position indicator badge */}
            <div className="flex items-center gap-2 self-start sm:self-auto rounded-full border border-border/70 bg-card/70 px-3 py-1 text-xs text-muted-foreground shadow-2xs backdrop-blur-xs">
              <span className="relative flex size-2">
                <span className="absolute inline-flex size-full animate-ping rounded-full bg-primary opacity-60" />
                <span className="relative inline-flex size-2 rounded-full bg-primary" />
              </span>
              <span className="font-semibold text-foreground">Phase 0{activeStep + 1} of 05</span>
              <span className="hidden sm:inline text-muted-foreground">&middot; Auto-switches on scroll</span>
            </div>
          </div>

          {/* ── Dynamic Step Cards ── */}
          <div
            className="mt-6 flex overflow-x-auto no-scrollbar gap-2 pb-1 snap-x snap-mandatory lg:grid lg:grid-cols-5 lg:gap-3"
            role="tablist"
            aria-label="Exam workflow phases"
          >
            {STEPS.map((step, i) => {
              const Icon = step.icon
              const isActive = activeStep === i
              return (
                <button
                  key={step.title}
                  ref={(el) => { cardRefs.current[i] = el }}
                  type="button"
                  role="tab"
                  aria-selected={isActive}
                  tabIndex={0}
                  onClick={() => handleStepClick(i)}
                  className={cn(
                    'group relative flex shrink-0 w-[200px] snap-center sm:w-[220px] lg:w-auto flex-col justify-between overflow-hidden rounded-xl border p-3.5 text-left transition-all duration-300 outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer',
                    isActive
                      ? 'border-primary/80 bg-card shadow-[0_4px_24px_-4px_rgba(10,94,248,0.18)] dark:shadow-[0_4px_28px_-4px_rgba(10,94,248,0.28)] ring-1 ring-primary/30 -translate-y-0.5'
                      : 'border-border/70 bg-card/40 hover:border-primary/40 hover:bg-card/80 hover:-translate-y-0.5 hover:shadow-xs',
                  )}
                >
                  {/* Top active indicator line */}
                  {isActive && (
                    <div className="absolute top-0 left-0 h-1 w-full bg-primary shadow-[0_0_10px_rgba(10,94,248,0.5)]" />
                  )}

                  <div className="space-y-2">
                    <div className="flex items-center justify-between gap-2">
                      <span
                        className={cn(
                          'inline-flex size-6.5 items-center justify-center rounded-lg text-xs font-semibold tabular-nums transition-colors',
                          isActive
                            ? 'bg-primary text-primary-foreground shadow-xs'
                            : 'bg-muted text-muted-foreground group-hover:bg-primary/10 group-hover:text-primary',
                        )}
                      >
                        0{i + 1}
                      </span>
                      <span className="text-[0.6875rem] font-medium tracking-tight text-muted-foreground">
                        {step.tag}
                      </span>
                    </div>

                    <div className="flex items-start gap-2">
                      <Icon
                        className={cn(
                          'size-4 shrink-0 mt-0.5 transition-colors',
                          isActive ? 'text-primary' : 'text-muted-foreground group-hover:text-foreground',
                        )}
                      />
                      <h3
                        className={cn(
                          'text-xs sm:text-sm font-semibold leading-snug transition-colors',
                          isActive ? 'text-foreground font-bold' : 'text-foreground/90',
                        )}
                      >
                        {step.title}
                      </h3>
                    </div>

                    <p className="text-[0.6875rem] sm:text-xs leading-relaxed text-muted-foreground line-clamp-2">
                      {step.shortText}
                    </p>
                  </div>

                  <div className="mt-3 flex items-center justify-between pt-2 border-t border-border/40 text-[0.6875rem]">
                    <span className={cn('font-medium', isActive ? 'text-primary' : 'text-muted-foreground')}>
                      {isActive ? 'Previewing now' : 'Click to inspect'}
                    </span>
                    <ArrowRightIcon
                      className={cn(
                        'size-3 transition-transform',
                        isActive ? 'translate-x-0.5 text-primary' : 'opacity-40 group-hover:translate-x-0.5 group-hover:opacity-100',
                      )}
                    />
                  </div>
                </button>
              )
            })}
          </div>

          {/* ── Live Simulation Stage: Dynamic Showcase Window ── */}
          <div className="relative mt-5 sm:mt-6 overflow-hidden rounded-2xl border border-border/80 bg-card shadow-sheet transition-all duration-300 hover:shadow-lg">
            {/* Ambient top edge highlight line */}
            <div className="absolute inset-x-0 top-0 h-px bg-gradient-to-r from-transparent via-primary/50 to-transparent pointer-events-none" />

            {/* Showcase top header */}
            <div className="flex flex-wrap items-center justify-between gap-3 border-b bg-muted/30 px-4 py-2.5 sm:px-5 sm:py-3">
              <div className="flex items-center gap-3">
                <div className="flex items-center gap-2">
                  <span className="relative flex size-2">
                    <span className="absolute inline-flex size-full animate-ping rounded-full bg-primary opacity-60 motion-reduce:hidden" />
                    <span className="relative inline-flex size-2 rounded-full bg-primary" />
                  </span>
                  <span className="text-xs font-semibold tracking-wide text-foreground">
                    Phase 0{activeStep + 1} &middot; {STEPS[activeStep].tag}
                  </span>
                </div>
                {/* Phase step indicator pills */}
                <div className="hidden sm:flex items-center gap-1.5 pl-2 border-l border-border/60" aria-hidden="true">
                  {STEPS.map((_, idx) => (
                    <button
                      key={idx}
                      type="button"
                      onClick={() => handleStepClick(idx)}
                      className={cn(
                        'h-1.5 rounded-full transition-all duration-300 cursor-pointer',
                        idx === activeStep ? 'w-5 bg-primary shadow-xs' : 'w-1.5 bg-muted-foreground/30 hover:bg-muted-foreground/50',
                      )}
                      title={`Jump to Phase 0${idx + 1}`}
                      aria-label={`Jump to Phase 0${idx + 1}`}
                    />
                  ))}
                </div>
              </div>

              <p className="hidden text-xs text-muted-foreground md:block">
                {STEPS[activeStep].description}
              </p>

              <div className="flex items-center gap-2 text-xs text-muted-foreground">
                <span className="inline-flex items-center gap-1.5 rounded-full bg-primary/10 px-2.5 py-0.5 font-medium text-primary">
                  <SparklesIcon className="size-3" />
                  Interactive preview
                </span>
              </div>
            </div>

            {/* Dynamic Panel Content based on activeStep with smooth transition */}
            <div className="p-4 sm:p-6">
          <div key={activeStep} className="animate-workflow-fade space-y-4">
            {activeStep === 0 && (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="flex flex-wrap gap-1.5" role="radiogroup" aria-label="Environment templates">
                  {(['java', 'python', 'node', 'cpp'] as const).map((lang) => (
                    <button
                      key={lang}
                      type="button"
                      onClick={() => setSelectedLanguage(lang)}
                      className={cn(
                        'rounded-lg px-3 py-1.5 text-xs font-medium transition-colors',
                        selectedLanguage === lang
                          ? 'bg-primary text-primary-foreground shadow-xs'
                          : 'bg-muted/60 text-muted-foreground hover:bg-muted hover:text-foreground',
                      )}
                    >
                      {lang === 'java' && 'Java 25 + Maven'}
                      {lang === 'python' && 'Python 3.12 + PyTest'}
                      {lang === 'node' && 'Node.js 22 + Vitest'}
                      {lang === 'cpp' && 'C++23 + CMake'}
                    </button>
                  ))}
                </div>
                <div className="flex items-center gap-2 text-xs text-muted-foreground">
                  <ShieldCheckIcon className="size-3.5 text-success" />
                  <span>Strict zero-egress offline firewall active</span>
                </div>
              </div>

              {/* Terminal View */}
              <div key={selectedLanguage} className="animate-workflow-fade overflow-hidden rounded-xl border border-border/80 bg-neutral-950 font-mono text-xs text-neutral-200 shadow-inner">
                <div className="flex items-center justify-between border-b border-neutral-800 bg-neutral-900/80 px-4 py-2 text-neutral-400">
                  <div className="flex items-center gap-2">
                    <span className="size-2.5 rounded-full bg-red-500/80" />
                    <span className="size-2.5 rounded-full bg-yellow-500/80" />
                    <span className="size-2.5 rounded-full bg-green-500/80" />
                    <TerminalIcon className="ml-2 size-3.5 text-neutral-400" />
                    <span className="text-[0.6875rem] font-sans text-neutral-400">runner-node · docker-engine build</span>
                  </div>
                  <span className="text-[0.6875rem] text-neutral-500">isolated container</span>
                </div>
                <div className="space-y-1.5 p-4 text-[0.8125rem] leading-relaxed">
                  <p className="text-neutral-400">
                    <span className="text-emerald-400">$</span> proctorlab-runner build --template={selectedLanguage} --offline-check
                  </p>
                  <p className="text-neutral-300">
                    [1/4] Pulling lightweight code-server base image... <span className="text-emerald-400">DONE (320ms)</span>
                  </p>
                  <p className="text-neutral-300">
                    [2/4] Toolchain & dependencies: caching offline package repositories...{' '}
                    <span className="text-emerald-400">LOCKED (48 packages)</span>
                  </p>
                  <p className="text-neutral-300">
                    [3/4] Starter test suite compilation... <span className="text-emerald-400">PASS (0 failed)</span>
                  </p>
                  <p className="text-neutral-300">
                    [4/4] Network perimeter test: curl 8.8.8.8 &rarr; <span className="text-amber-400 font-semibold">DROPPED (0 egress)</span>
                  </p>
                  <div className="pt-2 flex flex-wrap items-center gap-3 text-xs text-neutral-400 border-t border-neutral-800/80 mt-2">
                    <span className="text-emerald-400 font-semibold">✔ Image built: proctorlab/{selectedLanguage}-workspace:latest</span>
                    <span>• Footprint: 0.93 GB RAM</span>
                    <span>• Startup latency: &lt; 500ms</span>
                  </div>
                </div>
              </div>
            </div>
          )}

          {activeStep === 1 && (
            <div className="grid gap-6 md:grid-cols-2">
              <div className="space-y-4 rounded-xl border bg-muted/20 p-4.5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold uppercase text-muted-foreground">Session Configuration</span>
                  <span className="inline-flex items-center gap-1 rounded-full bg-primary/10 px-2 py-0.5 text-[0.6875rem] font-medium text-primary">
                    <ClockIcon className="size-3" /> Scheduled
                  </span>
                </div>
                <div>
                  <h4 className="text-base font-semibold">CS304: Distributed Systems Final Exam</h4>
                  <p className="text-xs text-muted-foreground">Duration: 120 minutes · Security: Secure Client Desktop</p>
                </div>

                <div className="rounded-lg border bg-card p-3 space-y-1.5">
                  <label className="text-[0.6875rem] font-semibold text-muted-foreground uppercase">Session Access Code</label>
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-mono text-xl font-bold tracking-widest text-primary">PL-9284</span>
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={handleCopyCode}
                      className="h-8 gap-1.5 text-xs"
                    >
                      {copiedCode ? <CheckIcon className="size-3.5 text-success" /> : <CopyIcon className="size-3.5" />}
                      <span>{copiedCode ? 'Copied' : 'Copy code'}</span>
                    </Button>
                  </div>
                  <p className="text-[0.6875rem] text-muted-foreground">Delivered automatically in candidate invitation emails via Mailpit.</p>
                </div>

                <div className="flex items-center justify-between text-xs text-muted-foreground pt-1">
                  <span>Pre-warmed sandbox capacity:</span>
                  <span className="font-semibold text-foreground">30 / 30 slots ready</span>
                </div>
              </div>

              <div className="space-y-3 rounded-xl border bg-muted/20 p-4.5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold uppercase text-muted-foreground">Candidates Roster (CSV Imported)</span>
                  <span className="text-xs text-muted-foreground">3 candidates sample</span>
                </div>

                <div className="space-y-2">
                  {[
                    { email: 'student1@proctorlab.test', status: 'Invite Delivered', badge: 'default' },
                    { email: 'sarah.k@engineering.edu', status: 'Launch Ticket Generated', badge: 'secondary' },
                    { email: 'ahmed.r@polytech.tn', status: 'Waiting Access Code', badge: 'outline' },
                  ].map((cand) => (
                    <div key={cand.email} className="flex items-center justify-between rounded-lg border bg-card p-2.5 text-xs">
                      <div>
                        <p className="font-medium text-foreground">{cand.email}</p>
                        <p className="text-[0.6875rem] text-muted-foreground">Individual token derived with HMAC</p>
                      </div>
                      <span className="inline-flex rounded-md bg-muted px-2 py-1 text-[0.6875rem] font-medium text-foreground">
                        {cand.status}
                      </span>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          )}

          {activeStep === 2 && (
            <div className="grid gap-6 md:grid-cols-2">
              <div className="space-y-3 rounded-xl border bg-muted/20 p-4.5">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-1.5">
                    <SmartphoneIcon className="size-4 text-primary" />
                    <span className="text-xs font-semibold uppercase text-foreground">Mobile Phone Check-in</span>
                  </div>
                  <span className="rounded-full bg-success/10 px-2 py-0.5 text-[0.6875rem] font-medium text-success">
                    Paired (HTTPS :8443)
                  </span>
                </div>
                <div className="flex items-center gap-3 rounded-lg border bg-card p-3">
                  <div className="grid size-12 shrink-0 place-items-center rounded-md bg-muted text-foreground">
                    <QrCodeIcon className="size-7 text-primary" />
                  </div>
                  <div className="min-w-0 flex-1 space-y-0.5 text-xs">
                    <p className="font-semibold text-foreground">One-time QR Pairing</p>
                    <p className="text-muted-foreground">Candidate scans QR from phone camera. No mobile app install needed.</p>
                  </div>
                </div>

                <div className="space-y-2 text-xs">
                  <div className="flex items-center justify-between rounded-md border bg-card px-3 py-2">
                    <span className="text-muted-foreground">Face & Student ID Match:</span>
                    <span className="font-semibold text-success">98.6% match (Verified)</span>
                  </div>
                  <div className="flex items-center justify-between rounded-md border bg-card px-3 py-2">
                    <span className="text-muted-foreground">360° Room Sweep:</span>
                    <span className="font-semibold text-success">0 secondary monitors</span>
                  </div>
                </div>
              </div>

              <div className="space-y-3 rounded-xl border bg-muted/20 p-4.5">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-1.5">
                    <MonitorIcon className="size-4 text-primary" />
                    <span className="text-xs font-semibold uppercase text-foreground">Secure Client Gaze Calibration</span>
                  </div>
                  <span className="rounded-full bg-success/10 px-2 py-0.5 text-[0.6875rem] font-medium text-success">
                    Calibrated
                  </span>
                </div>

                <div className="rounded-lg border bg-card p-3 space-y-2">
                  <div className="flex justify-between text-xs">
                    <span className="text-muted-foreground">5-Point Iris Tracking:</span>
                    <span className="font-mono text-primary font-semibold">Center · TL · TR · BL · BR</span>
                  </div>
                  <div className="grid grid-cols-3 gap-1.5 py-1 text-center font-mono text-[0.6875rem]">
                    <div className="rounded border bg-success/10 p-1.5 text-success">Top-Left ✓</div>
                    <div className="rounded border bg-muted/40 p-1.5 text-muted-foreground">Screen</div>
                    <div className="rounded border bg-success/10 p-1.5 text-success">Top-Right ✓</div>
                    <div className="rounded border bg-muted/40 p-1.5 text-muted-foreground">Camera</div>
                    <div className="rounded border bg-success/20 p-1.5 font-bold text-success">Center ✓</div>
                    <div className="rounded border bg-muted/40 p-1.5 text-muted-foreground">Webcam</div>
                    <div className="rounded border bg-success/10 p-1.5 text-success">Bot-Left ✓</div>
                    <div className="rounded border bg-muted/40 p-1.5 text-muted-foreground">Keyboard</div>
                    <div className="rounded border bg-success/10 p-1.5 text-success">Bot-Right ✓</div>
                  </div>
                  <p className="text-[0.6875rem] text-muted-foreground">
                    Keyboard gaze dampening active: looking down while typing is calibrated as normal coding activity.
                  </p>
                </div>
              </div>
            </div>
          )}

          {activeStep === 3 && (
            <div className="space-y-4">
              <div className="grid gap-6 md:grid-cols-[1fr_1.1fr]">
                {/* Interactive Seating Matrix */}
                <div className="space-y-3 rounded-xl border bg-muted/20 p-4">
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-semibold uppercase text-muted-foreground">Live Seating Plan</span>
                    <span className="inline-flex items-center gap-1 text-xs text-success">
                      <span className="size-1.5 rounded-full bg-success animate-pulse" />
                      STOMP Stream Active
                    </span>
                  </div>

                  <div className="grid grid-cols-4 gap-2">
                    {[
                      { id: 'AB', status: 'Writing code', color: 'success' },
                      { id: 'SM', status: 'Writing code', color: 'success' },
                      { id: 'RT', status: 'Writing code', color: 'success' },
                      { id: 'LF', status: 'Look-away flag', color: 'warning' },
                      { id: 'OM', status: 'Writing code', color: 'success' },
                      { id: 'IB', status: 'Writing code', color: 'success' },
                      { id: 'HC', status: 'Running tests', color: 'primary' },
                      { id: 'MJ', status: 'Phone detected', color: 'destructive' },
                    ].map((seat) => (
                      <button
                        key={seat.id}
                        type="button"
                        onClick={() => setSelectedSeat(seat.id)}
                        className={cn(
                          'rounded-lg border p-2 text-left transition-all',
                          selectedSeat === seat.id
                            ? 'border-primary bg-primary/10 ring-1 ring-primary'
                            : 'border-border bg-card hover:border-primary/40',
                        )}
                      >
                        <div className="flex items-center justify-between">
                          <span className="font-semibold text-xs">{seat.id}</span>
                          <span
                            className={cn(
                              'size-2 rounded-full',
                              seat.color === 'success' && 'bg-success',
                              seat.color === 'warning' && 'bg-warning',
                              seat.color === 'primary' && 'bg-primary',
                              seat.color === 'destructive' && 'bg-destructive animate-pulse',
                            )}
                          />
                        </div>
                        <p className="mt-1 truncate text-[0.6875rem] text-muted-foreground">{seat.status}</p>
                      </button>
                    ))}
                  </div>
                  <p className="text-[0.6875rem] text-muted-foreground">Click a seat to inspect candidate telemetry.</p>
                </div>

                {/* Telemetry Stream */}
                <div key={selectedSeat} className="animate-workflow-fade space-y-3 rounded-xl border bg-muted/20 p-4 font-mono text-xs">
                  <div className="flex items-center justify-between border-b pb-2">
                    <span className="font-semibold font-sans text-xs uppercase text-foreground">
                      Selected: Seat {selectedSeat} Telemetry Feed
                    </span>
                    <span className="text-[0.6875rem] text-muted-foreground">HMAC-SHA256 Signed</span>
                  </div>

                  <div className="space-y-1.5 text-[0.8125rem]">
                    <p className="text-muted-foreground">
                      <span className="text-primary">[10:14:02]</span> Heartbeat received (Epoch 1, Batch #14, seq 42)
                    </p>
                    <p className="text-muted-foreground">
                      <span className="text-primary">[10:14:15]</span> Keystroke telemetry: CalculatorTest.java (+28 lines)
                    </p>
                    <p className="text-muted-foreground">
                      <span className="text-primary">[10:14:28]</span> Gaze direction: keyboard (typing detected, alert dampened)
                    </p>
                    {selectedSeat === 'MJ' ? (
                      <p className="font-semibold text-destructive">
                        [10:14:40] ALERT: PHONE_DETECTED (Confidence 0.88). Evidence JPEG #9401 uploaded.
                      </p>
                    ) : (
                      <p className="text-success">[10:14:40] Host integrity: 1 display, 0 prohibited processes</p>
                    )}
                  </div>

                  <div className="flex items-center gap-2 pt-2 border-t font-sans">
                    <Button variant="outline" size="sm" className="h-7 text-xs">
                      Send Candidate Warning
                    </Button>
                    <Button variant="ghost" size="sm" className="h-7 text-xs text-primary">
                      Open Snapshot Evidence
                    </Button>
                  </div>
                </div>
              </div>
            </div>
          )}

          {activeStep === 4 && (
            <div className="grid gap-6 md:grid-cols-2">
              <div className="space-y-3 rounded-xl border bg-muted/20 p-4.5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold uppercase text-muted-foreground">Hidden Test Evaluation</span>
                  <span className="rounded-full bg-success/10 px-2 py-0.5 text-xs font-semibold text-success">
                    10/10 Tests Passed
                  </span>
                </div>

                <div className="space-y-1.5 rounded-lg border bg-card p-3 font-mono text-xs">
                  <div className="flex justify-between text-muted-foreground">
                    <span>testAddTwoNumbers()</span>
                    <span className="text-success font-semibold">PASS (12ms)</span>
                  </div>
                  <div className="flex justify-between text-muted-foreground">
                    <span>testDivisionByZeroException()</span>
                    <span className="text-success font-semibold">PASS (16ms)</span>
                  </div>
                  <div className="flex justify-between text-muted-foreground">
                    <span>testConcurrencyThreadSafety()</span>
                    <span className="text-success font-semibold">PASS (42ms)</span>
                  </div>
                  <div className="flex justify-between text-muted-foreground">
                    <span>testFloatingPointPrecisionBoundary()</span>
                    <span className="text-success font-semibold">PASS (19ms)</span>
                  </div>
                  <div className="border-t pt-2 mt-2 flex justify-between font-bold text-foreground">
                    <span>Final Grade:</span>
                    <span className="text-primary font-mono text-sm">20.0 / 20.0 (100%)</span>
                  </div>
                </div>
                <p className="text-[0.6875rem] text-muted-foreground">Graded in isolated Docker sandbox pool right after submission.</p>
              </div>

              <div className="space-y-3 rounded-xl border border-primary/30 bg-primary/[0.03] p-4.5">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-1.5">
                    <AwardIcon className="size-4 text-primary" />
                    <span className="text-xs font-semibold uppercase text-primary">Verified Credential Issued</span>
                  </div>
                  <span className="text-xs font-mono text-muted-foreground">PL-2026-9812</span>
                </div>

                <div className="rounded-lg border bg-card p-3.5 space-y-2 shadow-xs">
                  <div className="flex items-start justify-between">
                    <div>
                      <p className="text-xs text-muted-foreground">ProctorLab Official Certificate</p>
                      <h4 className="font-semibold text-sm">Full-Stack Java & Cloud Engineering</h4>
                    </div>
                    <span className="grid size-8 place-items-center rounded-full bg-success/15 text-success">
                      <CheckCircle2Icon className="size-5" />
                    </span>
                  </div>
                  <p className="text-xs text-muted-foreground">
                    Awarded to <span className="font-medium text-foreground">Student #1042</span> on passing all grading benchmarks.
                  </p>
                  <div className="flex items-center justify-between pt-2 border-t text-xs">
                    <span className="text-muted-foreground font-mono text-[0.6875rem]">SHA-256: 8b2f6ec2...70ab</span>
                    <button
                      type="button"
                      onClick={() => setVerifiedSeal((v) => !v)}
                      className={cn(
                        'font-medium text-xs transition-colors cursor-pointer',
                        verifiedSeal ? 'text-success font-semibold' : 'text-primary hover:underline',
                      )}
                    >
                      {verifiedSeal ? '✔ Cryptographically verified' : 'Verify signature \u2192'}
                    </button>
                  </div>
                </div>
              </div>
            </div>
          )}
          </div>
        </div>
      </div>
        </div>
      </div>
    </section>
  )
}

// ── The candidate's computer ─────────────────────────────────────────────

const CHECKS: { icon: LucideIcon; title: string; found: string }[] = [
  { icon: MonitorIcon, title: 'One screen', found: '1 screen' },
  { icon: ShieldCheckIcon, title: 'No chat, remote desktop or recording programs', found: 'None running' },
  { icon: CpuIcon, title: 'A real computer, not a virtual machine', found: 'Windows 11' },
  { icon: CameraIcon, title: 'A real camera, not a virtual one', found: 'Integrated camera' },
]

function ComputerChecks() {
  return (
    <section className="border-y bg-card">
      <div className="mx-auto grid max-w-6xl items-center gap-12 px-6 py-20 lg:grid-cols-2">
        <div className="max-w-lg space-y-5">
          <h2 className="text-3xl leading-tight font-semibold tracking-[-0.025em]">The exam opens only on a computer that is ready</h2>
          <p className="leading-relaxed text-muted-foreground">
            Candidates take the exam in the ProctorLab Secure Client. It checks the computer before the start and every few
            seconds after, locks the window, and tells the candidate exactly what to fix.
          </p>
          <p className="leading-relaxed text-muted-foreground">
            The server checks the same report again before it starts the attempt, and every event reaches it signed, so a
            modified client is noticed.
          </p>
        </div>

        <div className="rounded-2xl border bg-background p-2 shadow-sheet">
          <div className="flex items-center justify-between px-4 pt-3 pb-2">
            <p className="text-sm font-semibold">System check</p>
            <span className="inline-flex items-center gap-1.5 rounded-full bg-success/10 px-2.5 py-1 text-xs font-medium text-success">
              <ShieldCheckIcon className="size-3.5" /> All checks passed
            </span>
          </div>
          <ul className="divide-y rounded-xl bg-card">
            {CHECKS.map(({ icon: Icon, title, found }) => (
              <li key={title} className="flex items-center gap-3 px-4 py-3.5">
                <Icon className="size-4.5 shrink-0 text-muted-foreground" aria-hidden />
                <span className="min-w-0 flex-1 text-sm font-medium">{title}</span>
                <span className="shrink-0 text-xs text-muted-foreground">{found}</span>
              </li>
            ))}
          </ul>
        </div>
      </div>
    </section>
  )
}

// ── Who it is for ────────────────────────────────────────────────────────

const AUDIENCES: { who: string; what: string }[] = [
  { who: 'Universities', what: 'Run a practical exam for a whole class at once, with the same environment for every student.' },
  { who: 'Hiring teams', what: 'See how a candidate works in a real codebase before the interview, not how well they solve puzzles.' },
  { who: 'Certification centres', what: 'Deliver remote exams with identity checks and certificates that can be verified online.' },
  { who: 'Trainers', what: 'End a course with an assessment your learners can show, without running any servers yourself.' },
]

function Audiences() {
  return (
    <section className="mx-auto max-w-6xl px-6 py-20">
      <h2 className="max-w-2xl text-3xl leading-tight font-semibold tracking-[-0.025em]">Built for anyone who needs to know someone can code</h2>
      <dl className="mt-10 grid gap-x-10 gap-y-8 sm:grid-cols-2">
        {AUDIENCES.map(({ who, what }) => (
          <div key={who} className="space-y-1.5">
            <dt className="font-semibold">{who}</dt>
            <dd className="max-w-md leading-relaxed text-muted-foreground">{what}</dd>
          </div>
        ))}
      </dl>
    </section>
  )
}

function FinalCall({ onSignIn, onSignUp }: { onSignIn: () => void; onSignUp: () => void }) {
  return (
    <section className="mx-auto max-w-6xl px-6 pb-24">
      <div className="flex flex-col items-start justify-between gap-6 rounded-2xl border border-sidebar-border bg-sidebar p-8 text-sidebar-foreground sm:p-10 lg:flex-row lg:items-center">
        <div className="max-w-xl space-y-2">
          <h2 className="text-2xl font-semibold tracking-[-0.02em] text-sidebar-accent-foreground">Run your first session free</h2>
          <p className="text-sidebar-muted">Up to 30 candidates. After that, you pay per session for what it uses.</p>
        </div>
        <div className="flex flex-wrap gap-3">
          <Button size="lg" onClick={onSignUp} className="h-11 bg-sidebar-primary px-5 text-sidebar-primary-foreground hover:bg-sidebar-primary/90">
            Create an account
          </Button>
          <Button size="lg" variant="ghost" onClick={onSignIn}
            className="h-11 px-5 text-sidebar-accent-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground">
            I already have one
          </Button>
        </div>
      </div>
      <p className="mt-6 text-sm text-muted-foreground">
        Invited to an exam? Sign in with the email your invitation was sent to; your exam will be under My exams.
      </p>
    </section>
  )
}
