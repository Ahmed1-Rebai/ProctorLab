import { useEffect, useRef, useState, type ReactNode } from 'react'
import { cn } from '@proctorlab/ui/lib/utils'
import { BrowserFrame, PhoneFrame, Snapshot } from './frames'
import { LiveBoard, useSessionStep } from './LiveBoard'
import { useReducedMotion } from './motion'

type Step = { title: string; text: string; facts: string[]; screen: 'editor' | 'checkin' | 'exam' | 'live' | 'results' }

/** One session, in the order a teacher lives it. These are steps in time: they are numbered. */
const STEPS: Step[] = [
  {
    title: 'Write the exam',
    text: 'Multiple-choice questions, and a coding task that runs in an environment built from your own project.',
    facts: ['Your starter files, libraries and tools, checked to work offline', 'Hidden tests run against your solution before any candidate sees them'],
    screen: 'editor',
  },
  {
    title: 'Check in with the phone',
    text: 'Before the clock starts, the candidate shows who they are and where they are, on their own phone.',
    facts: ['A live selfie, an identity document and the four walls of the room', 'Approved by itself when every check passes, by a proctor otherwise'],
    screen: 'checkin',
  },
  {
    title: 'Sit the exam',
    text: 'In the Secure Client, the exam window stays in front, and the computer is checked every few seconds.',
    facts: ['A second screen or a blocked program hides the questions until it is fixed', 'Answers and code save by themselves'],
    screen: 'exam',
  },
  {
    title: 'Watch every seat',
    text: 'Every candidate on one screen, the ones who need you first, each flag with its photo.',
    facts: ['Green, amber and red, with the reason in words', 'Send a warning, a message, or end an attempt'],
    screen: 'live',
  },
  {
    title: 'Grade and certify',
    text: 'When time is up, hidden tests grade every submission. Results are ready before the room is empty.',
    facts: ['Scores, a pass mark and a CSV for your records', 'A certificate with a link anyone can check'],
    screen: 'results',
  },
]

/**
 * How it works: the steps on the left, and on the right the screen of the step being read, turning in as the page
 * scrolls. On small screens each step shows its screen under its text.
 */
export function Story() {
  const [current, setCurrent] = useState(0)
  const items = useRef<(HTMLLIElement | null)[]>([])

  useEffect(() => {
    const observer = new IntersectionObserver((entries) => {
      for (const entry of entries) {
        if (entry.isIntersecting) setCurrent(Number((entry.target as HTMLElement).dataset.step))
      }
    }, { rootMargin: '-45% 0px -45% 0px' })
    items.current.forEach((item) => item && observer.observe(item))
    return () => observer.disconnect()
  }, [])

  return (
    <section id="how" aria-labelledby="how-title" className="scroll-mt-16 border-b">
      <div className="mx-auto max-w-6xl px-6 pt-24 pb-8 lg:pt-32">
        <h2 id="how-title" className="max-w-2xl text-[2rem] leading-[1.1] font-semibold tracking-[-0.03em] sm:text-[2.75rem]">
          One session, from the first question to the certificate
        </h2>
        <p className="mt-4 max-w-xl text-lg text-muted-foreground">Everything a coding exam needs, in the order you use it.</p>
      </div>

      <div className="mx-auto grid max-w-6xl gap-x-16 px-6 pb-16 lg:grid-cols-[minmax(0,0.85fr)_minmax(0,1.15fr)] lg:pb-32">
        <ol className="relative">
          {/* The progress rail: filled up to the step being read. */}
          <span aria-hidden className="absolute top-3 bottom-3 left-[0.9375rem] hidden w-px bg-border lg:block" />
          <span aria-hidden className="absolute top-3 left-[0.9375rem] hidden w-px bg-primary transition-[height] duration-500 lg:block"
            style={{ height: `calc(${(current / (STEPS.length - 1)) * 100}% - ${(current / (STEPS.length - 1)) * 1.5}rem)` }} />
          {STEPS.map((step, index) => (
            <li key={step.title} ref={(element) => { items.current[index] = element }} data-step={index}
              aria-current={index === current ? 'step' : undefined}
              className="relative flex gap-5 py-10 lg:min-h-[62vh] lg:items-center lg:py-0">
              <span aria-hidden className={cn('relative z-10 grid size-8 shrink-0 place-items-center rounded-full text-sm font-semibold tabular-nums transition-colors duration-300',
                index <= current ? 'bg-primary text-primary-foreground' : 'bg-muted text-muted-foreground')}>
                {index + 1}
              </span>
              <div className={cn('min-w-0 transition-opacity duration-300 lg:max-w-md', index === current ? 'opacity-100' : 'lg:opacity-45')}>
                <h3 className="text-[1.375rem] leading-tight font-semibold tracking-[-0.015em]">{step.title}</h3>
                <p className="mt-2 text-[1.0625rem] leading-relaxed text-muted-foreground">{step.text}</p>
                <ul className="mt-4 space-y-2">
                  {step.facts.map((fact) => (
                    <li key={fact} className="flex gap-2.5 text-[0.9375rem]">
                      <span aria-hidden className="mt-2.5 h-px w-3 shrink-0 bg-primary" />
                      {fact}
                    </li>
                  ))}
                </ul>
                <div className="mt-8 lg:hidden"><Screen screen={step.screen} /></div>
              </div>
            </li>
          ))}
        </ol>

        {/* Large screens: the screen of the step being read, held in place while the steps scroll by. */}
        <div className="hidden lg:block">
          <div className="sticky top-[calc(50vh-15rem)] h-[30rem] [perspective:2000px]">
            {STEPS.map((step, index) => (
              <div key={step.title} aria-hidden={index !== current}
                data-state={index === current ? 'current' : index < current ? 'after' : 'before'}
                className="welcome-frame absolute inset-0 grid place-items-center">
                <Screen screen={step.screen} active={index === current} />
              </div>
            ))}
          </div>
        </div>
      </div>
    </section>
  )
}

function Screen({ screen, active = true }: { screen: Step['screen']; active?: boolean }) {
  switch (screen) {
    case 'editor':
      return <Window title="Teacher: the exam"><Snapshot name="editor" alt="The exam editor: the exam's details and its questions, each with its marks." /></Window>
    case 'checkin':
      return (
        <div className="flex w-full items-center justify-center gap-8">
          <PhoneFrame className="w-56 shrink-0">
            <Snapshot name="checkin" alt="The phone check-in: the candidate types the code shown on their computer." />
          </PhoneFrame>
          <ul className="hidden max-w-[13rem] space-y-3 text-sm xl:block" aria-hidden>
            {['Live selfie', 'Identity document', 'Room, four walls', 'Face at the desk', 'Gaze calibration'].map((item, i) => (
              <li key={item} className="flex items-center gap-2.5 rounded-lg bg-card px-3 py-2 shadow-sheet">
                <span className={cn('size-2 rounded-full', i < 3 ? 'bg-success' : 'bg-muted-foreground/40')} />
                {item}
              </li>
            ))}
          </ul>
        </div>
      )
    case 'exam':
      return <Window title="Candidate: the exam"><Snapshot name="exam" alt="The candidate's exam: the time left, a question navigator, and the questions." /></Window>
    case 'live':
      return <LiveWindow active={active} />
    case 'results':
      return (
        <div className="relative w-full">
          <Window title="Teacher: results"><Snapshot name="results" alt="The session's results: each candidate's status, submission time and score." /></Window>
          <div className="absolute -right-4 -bottom-10 w-56 overflow-hidden rounded-xl shadow-raised ring-1 ring-black/5 dark:ring-white/10">
            <Snapshot name="score" alt="The candidate's screen after handing in: 9 of 10 points." />
          </div>
        </div>
      )
  }
}

function Window({ title, children }: { title: string; children: ReactNode }) {
  return <BrowserFrame title={title} className="w-full">{children}</BrowserFrame>
}

function LiveWindow({ active }: { active: boolean }) {
  const reduced = useReducedMotion()
  const ref = useRef<HTMLDivElement>(null)
  const step = useSessionStep(reduced || !active, ref, 2200)
  return (
    <div ref={ref} className="w-full">
      <Window title="Proctor: live dashboard"><LiveBoard step={step} /></Window>
    </div>
  )
}
