import { useEffect, useState } from 'react'
import { Logo } from '@proctorlab/ui/brand/Logo'
import { Button } from '@proctorlab/ui/components/button'
import { ThemeToggle } from '@proctorlab/ui/components/ThemeToggle'
import { useTheme } from '@proctorlab/ui/lib/color-scheme'
import { cn } from '@proctorlab/ui/lib/utils'
import { Hero } from './Hero'
import { Integrity } from './Integrity'
import { Story } from './Story'
import './welcome.css'

/**
 * The public welcome page: what a visitor who is not signed in sees at "/". It shows both sides of an exam (the
 * candidate's screen and the proctor's), walks through one session from the first question to the certificate, says
 * what is checked, and leads to sign-up, sign-in and the prices. The screens are the product's own: real screenshots
 * and the dashboard's real seat cards.
 */
export function WelcomePage({ onSignIn, onSignUp }: { onSignIn: () => void; onSignUp: () => void }) {
  const overHero = useOverHero()
  const scrolled = useScrolled()
  const { dark } = useTheme()
  const onNavy = overHero || dark

  return (
    <div className="min-h-svh bg-background text-foreground">
      <a href="#content"
        className="sr-only focus-visible:not-sr-only focus-visible:fixed focus-visible:top-3 focus-visible:left-3 focus-visible:z-[60] focus-visible:rounded-md focus-visible:bg-primary focus-visible:px-3 focus-visible:py-2 focus-visible:text-primary-foreground">
        Skip to content
      </a>

      <header className={cn('fixed inset-x-0 top-0 z-50 transition-colors duration-300',
        overHero ? (scrolled ? 'bg-sidebar/80 backdrop-blur-md' : 'bg-transparent') : 'border-b bg-background/85 backdrop-blur-md')}>
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between gap-4 px-6">
          <a href="/" aria-label="ProctorLab home" className="rounded-md"><Logo onDark={onNavy} className="h-8" /></a>
          <nav aria-label="Public" className="flex items-center gap-1 sm:gap-2">
            {[['#how', 'How it works'], ['/pricing', 'Pricing'], ['/verify', 'Verify a certificate']].map(([href, label]) => (
              <a key={href} href={href}
                className={cn('hidden rounded-md px-3 py-2 text-sm transition-colors md:inline-block',
                  overHero ? 'text-sidebar-foreground hover:text-sidebar-accent-foreground' : 'text-muted-foreground hover:text-foreground')}>
                {label}
              </a>
            ))}
            <ThemeToggle onDark={overHero} />
            <Button variant="ghost" onClick={onSignIn}
              className={overHero ? 'text-sidebar-accent-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground' : undefined}>
              Sign in
            </Button>
            <Button onClick={onSignUp}
              className={cn('hidden sm:inline-flex', overHero && 'bg-sidebar-primary text-sidebar-primary-foreground hover:bg-sidebar-primary/90')}>
              Create an account
            </Button>
          </nav>
        </div>
      </header>

      <main>
        <Hero onSignUp={onSignUp} />
        <Story />
        <Integrity />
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

/** Whether the top bar lies over the navy hero (it is then transparent, in light text). */
function useOverHero() {
  const [over, setOver] = useState(true)
  useEffect(() => {
    let frame = 0
    const update = () => {
      frame = 0
      const hero = document.getElementById('content')
      setOver(!hero || hero.getBoundingClientRect().bottom > 64)
    }
    const schedule = () => { if (!frame) frame = requestAnimationFrame(update) }
    update()
    window.addEventListener('scroll', schedule, { passive: true })
    window.addEventListener('resize', schedule)
    return () => {
      window.removeEventListener('scroll', schedule)
      window.removeEventListener('resize', schedule)
      cancelAnimationFrame(frame)
    }
  }, [])
  return over
}

/** Whether the page has moved at all: the bar over the hero then gets a backdrop, so text never runs under it. */
function useScrolled() {
  const [scrolled, setScrolled] = useState(false)
  useEffect(() => {
    const update = () => setScrolled(window.scrollY > 8)
    update()
    window.addEventListener('scroll', update, { passive: true })
    return () => window.removeEventListener('scroll', update)
  }, [])
  return scrolled
}

const AUDIENCES: { who: string; what: string }[] = [
  { who: 'Universities', what: 'A practical exam for a whole class at once, with the same environment for every student and results before the room is empty.' },
  { who: 'Hiring teams', what: 'See how a candidate works in a real codebase before the interview, not how well they solve puzzles.' },
  { who: 'Certification centres', what: 'Remote exams with identity checks, a proctor on every session, and certificates that can be verified online.' },
  { who: 'Trainers', what: 'End a course with an assessment your learners can show, without running a single server yourself.' },
]

function Audiences() {
  return (
    <section aria-labelledby="audiences-title" className="mx-auto max-w-6xl px-6 py-24 lg:py-32">
      <h2 id="audiences-title" className="max-w-2xl text-[2rem] leading-[1.1] font-semibold tracking-[-0.03em] sm:text-[2.75rem]">
        For anyone who needs to know someone can code
      </h2>
      <dl className="mt-14 grid gap-x-12 sm:grid-cols-2">
        {AUDIENCES.map(({ who, what }) => (
          <div key={who} className="border-t py-8">
            <dt className="text-xl font-semibold tracking-[-0.01em]">{who}</dt>
            <dd className="mt-2 max-w-md text-[1.0625rem] leading-relaxed text-muted-foreground">{what}</dd>
          </div>
        ))}
      </dl>
    </section>
  )
}

function FinalCall({ onSignIn, onSignUp }: { onSignIn: () => void; onSignUp: () => void }) {
  return (
    <section className="mx-auto max-w-6xl px-6 pb-24">
      <div className="relative overflow-hidden rounded-3xl bg-sidebar px-8 py-14 text-sidebar-foreground sm:px-14 sm:py-16">
        <div aria-hidden className="pointer-events-none absolute inset-0 opacity-[0.08]"
          style={{
            backgroundImage: 'linear-gradient(to right, white 1px, transparent 1px), linear-gradient(to bottom, white 1px, transparent 1px)',
            backgroundSize: '48px 48px',
            maskImage: 'radial-gradient(ellipse 60% 90% at 85% 50%, black, transparent)',
          }} />
        <div className="relative flex flex-col gap-10 lg:flex-row lg:items-end lg:justify-between">
          <div className="max-w-xl">
            <h2 className="text-[2rem] leading-[1.1] font-semibold tracking-[-0.03em] text-sidebar-accent-foreground sm:text-[2.5rem]">
              Run your first session free
            </h2>
            <p className="mt-4 text-lg text-sidebar-foreground">
              Up to 30 candidates. After that, a session costs what it uses: its environment, its length and its candidates.
            </p>
          </div>
          <div className="flex flex-wrap gap-3">
            <Button size="lg" onClick={onSignUp} className="h-12 bg-sidebar-primary px-6 text-base text-sidebar-primary-foreground hover:bg-sidebar-primary/90">
              Create an account
            </Button>
            <Button size="lg" variant="ghost" asChild
              className="h-12 px-5 text-base text-sidebar-accent-foreground ring-1 ring-sidebar-border hover:bg-sidebar-accent hover:text-sidebar-accent-foreground">
              <a href="/pricing">See the pricing</a>
            </Button>
          </div>
        </div>
      </div>
      <p className="mt-6 text-sm text-muted-foreground">
        Invited to an exam?{' '}
        <button type="button" onClick={onSignIn} className="font-medium text-primary underline-offset-4 hover:underline">Sign in</button>{' '}
        with the email your invitation was sent to: your exam is under My exams.
      </p>
    </section>
  )
}
