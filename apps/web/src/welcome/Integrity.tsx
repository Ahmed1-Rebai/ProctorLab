import {
  AppWindowIcon, CpuIcon, EyeOffIcon, HeadphonesIcon, HouseIcon, IdCardIcon, LogOutIcon, MonitorIcon, ScanFaceIcon,
  ShieldCheckIcon, SmartphoneIcon, UsersIcon, WifiOffIcon, type LucideIcon,
} from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { cn } from '@proctorlab/ui/lib/utils'
import { useInView, useReducedMotion } from './motion'

const BEFORE: { icon: LucideIcon; title: string; text: string }[] = [
  { icon: IdCardIcon, title: 'Who it is', text: 'A live selfie compared with an identity document, on the candidate’s phone.' },
  { icon: HouseIcon, title: 'Where they are', text: 'The four walls and the desk, searched for phones, screens and other people.' },
  { icon: MonitorIcon, title: 'What they use', text: 'One screen, no blocked program, not a virtual machine, a camera that works.' },
  { icon: ScanFaceIcon, title: 'How they look at it', text: 'Their face at the desk, and where their eyes land on the screen.' },
]

type Signal = { icon: LucideIcon; label: string; source: 'Camera' | 'Computer' | 'Server'; severity: 'MEDIUM' | 'HIGH' }

/** What is noticed during the exam: the same events the proctor's dashboard shows, in the same words. */
const DURING: Signal[] = [
  { icon: SmartphoneIcon, label: 'Phone', source: 'Camera', severity: 'HIGH' },
  { icon: MonitorIcon, label: 'Second screen', source: 'Computer', severity: 'HIGH' },
  { icon: UsersIcon, label: 'Another person', source: 'Camera', severity: 'HIGH' },
  { icon: EyeOffIcon, label: 'Looking away', source: 'Camera', severity: 'MEDIUM' },
  { icon: AppWindowIcon, label: 'Blocked program', source: 'Computer', severity: 'HIGH' },
  { icon: HeadphonesIcon, label: 'Headphones or earbuds', source: 'Camera', severity: 'MEDIUM' },
  { icon: LogOutIcon, label: 'Left the exam window', source: 'Computer', severity: 'MEDIUM' },
  { icon: CpuIcon, label: 'Virtual machine', source: 'Computer', severity: 'HIGH' },
  { icon: WifiOffIcon, label: 'Secure Client silent', source: 'Server', severity: 'MEDIUM' },
]

/** The order the example flags arrive in: never twice the same tile in a row. */
const SEQUENCE = [0, 3, 6, 1, 5, 2, 8, 4, 7]

export function Integrity() {
  const reduced = useReducedMotion()
  const grid = useRef<HTMLUListElement>(null)
  const inView = useInView(grid)
  const [tick, setTick] = useState(0)
  useEffect(() => {
    if (reduced || !inView) return
    const timer = setInterval(() => setTick((t) => t + 1), 1900)
    return () => clearInterval(timer)
  }, [reduced, inView])
  const lit = reduced ? -1 : SEQUENCE[tick % SEQUENCE.length]

  return (
    <section aria-labelledby="integrity-title" className="bg-card">
      <div className="mx-auto max-w-6xl px-6 py-24 lg:py-32">
        <div className="max-w-2xl">
          <h2 id="integrity-title" className="text-[2rem] leading-[1.1] font-semibold tracking-[-0.03em] sm:text-[2.75rem]">
            Checked before the clock starts, and while it runs
          </h2>
          <p className="mt-4 text-lg text-muted-foreground">
            The Secure Client and the camera report what they notice within seconds, signed, so a modified client is noticed too.
            The proctor decides; nothing is held against a candidate without a person looking at it.
          </p>
        </div>

        <div className="mt-14 grid gap-12 lg:grid-cols-[minmax(0,0.9fr)_minmax(0,1.1fr)] lg:gap-16">
          <div>
            <h3 className="flex items-center gap-2 text-lg font-semibold"><ShieldCheckIcon className="size-5 text-success" aria-hidden /> Before the start</h3>
            <dl className="mt-5 divide-y border-y">
              {BEFORE.map(({ icon: Icon, title, text }) => (
                <div key={title} className="flex gap-4 py-5">
                  <Icon className="mt-0.5 size-5 shrink-0 text-muted-foreground" aria-hidden />
                  <div>
                    <dt className="font-medium">{title}</dt>
                    <dd className="mt-1 text-[0.9375rem] leading-relaxed text-muted-foreground">{text}</dd>
                  </div>
                </div>
              ))}
            </dl>
          </div>

          <div>
            <h3 className="flex items-center gap-2 text-lg font-semibold">
              <span className="relative flex size-2.5" aria-hidden>
                <span className={cn('absolute inline-flex size-full rounded-full bg-destructive opacity-60', !reduced && 'animate-ping')} />
                <span className="relative inline-flex size-2.5 rounded-full bg-destructive" />
              </span>
              During the exam
            </h3>
            <ul ref={grid} className="mt-5 grid grid-cols-2 gap-3 sm:grid-cols-3">
              {DURING.map(({ icon: Icon, label, source, severity }, index) => {
                const on = index === lit
                const red = severity === 'HIGH'
                return (
                  <li key={label}
                    className={cn('relative overflow-hidden rounded-xl bg-background p-4 shadow-sheet transition-[background-color,box-shadow] duration-500',
                      on && (red ? 'bg-destructive/8 shadow-none ring-1 ring-destructive/50' : 'bg-warning/10 shadow-none ring-1 ring-warning/50'))}>
                    <span aria-hidden className={cn('absolute inset-y-0 left-0 w-1 transition-colors duration-500',
                      on ? (red ? 'bg-destructive' : 'bg-warning') : 'bg-transparent')} />
                    <Icon className={cn('size-5 transition-colors duration-500', on ? (red ? 'text-destructive' : 'text-warning') : 'text-muted-foreground')} aria-hidden />
                    <p className="mt-3 text-[0.9375rem] leading-snug font-medium">{label}</p>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                      {on ? <span className={red ? 'text-destructive' : 'text-warning'}>just now</span> : source}
                      <span className="sr-only">, {red ? 'red' : 'amber'} flag</span>
                    </p>
                  </li>
                )
              })}
            </ul>
            <p className="mt-4 text-sm text-muted-foreground">Red flags need the proctor now, amber ones are worth a look. Each comes with its photo.</p>
          </div>
        </div>
      </div>
    </section>
  )
}
