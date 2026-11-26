import { useEffect, useState } from 'react'
import type { Alert, Seat } from '@/api/queries'
import { SeatCard } from '@/components/monitor/SeatCard'
import { cn } from '@proctorlab/ui/lib/utils'
import { useInView } from './motion'

type Flag = { type: Alert['type']; severity: Alert['severity'] }

/** One candidate of the example session, and what happens to them as the session goes on. */
type Person = { name: string; risk: number[]; status?: Seat['status'][]; flag?: (Flag | undefined)[] }

const GAZE: Flag = { type: 'GAZE_AWAY', severity: 'MEDIUM' }
const PHONE: Flag = { type: 'PHONE_DETECTED', severity: 'HIGH' }
const FOCUS: Flag = { type: 'FOCUS_LOST', severity: 'MEDIUM' }

/**
 * The example session, step by step (one column per step): a candidate looks away, another one's phone is seen by the
 * camera, a third finishes their check-in. Risk 0-39 is green, 40-69 amber, 70 and more red, as on the real dashboard.
 */
const PEOPLE: Person[] = [
  { name: 'Amira Benali', risk: [4, 4, 4, 4, 4] },
  { name: 'Youssef Karray', risk: [0, 0, 0, 2, 2], status: ['CHECK_IN_WAITING', 'CHECK_IN_WAITING', 'CHECK_IN_WAITING', 'IN_PROGRESS', 'IN_PROGRESS'] },
  { name: 'Lina Haddad', risk: [12, 46, 46, 46, 30], flag: [undefined, GAZE, GAZE, GAZE, GAZE] },
  { name: 'Omar Jaziri', risk: [8, 8, 82, 82, 82], flag: [undefined, undefined, PHONE, PHONE, PHONE] },
  { name: 'Ines Ferchichi', risk: [6, 6, 6, 6, 41], flag: [undefined, undefined, undefined, undefined, FOCUS] },
  { name: 'Sami Trabelsi', risk: [3, 3, 3, 3, 3] },
]

export const STEPS = PEOPLE[0].risk.length
/** The step at which the phone is seen: the moment the hero's signal crosses from the candidate to the proctor. */
export const PHONE_STEP = 2

const level = (risk: number): Seat['level'] => (risk >= 70 ? 'HIGH' : risk >= 40 ? 'MEDIUM' : 'LOW')

function seatsAt(step: number, now: number): Seat[] {
  return PEOPLE.map((person, index) => {
    const flag = person.flag?.[step]
    const firstSeen = person.flag?.findIndex((f) => f === flag) ?? step
    return {
      attemptId: `example-${index}`,
      email: `${person.name.toLowerCase().replace(' ', '.')}@university.test`,
      name: person.name,
      status: person.status?.[step] ?? 'IN_PROGRESS',
      deadline: null,
      online: true,
      risk: person.risk[step],
      level: level(person.risk[step]),
      flags: flag ? 1 : 0,
      phone: undefined as unknown as Seat['phone'],
      lastFlag: (flag ? {
        eventId: `example-${index}-${step}`, attemptId: `example-${index}`, candidate: person.name, type: flag.type, severity: flag.severity,
        occurredAt: new Date(now - (step - firstSeen) * 40_000 - 20_000).toISOString(),
        receivedAt: new Date(now - (step - firstSeen) * 40_000 - 20_000).toISOString(), data: {}, evidenceUrl: null, review: 'PENDING',
      } : undefined) as Seat['lastFlag'],
    }
  })
}

/**
 * The step of the example session: it moves on every few seconds while the board is on screen, and loops. With reduced
 * motion it stays on the step where the phone has been seen.
 */
export function useSessionStep(reduced: boolean, ref: React.RefObject<HTMLElement | null>, interval = 2600) {
  const inView = useInView(ref)
  const [step, setStep] = useState(reduced ? PHONE_STEP : 0)
  useEffect(() => {
    if (reduced) { setStep(PHONE_STEP); return }
    if (!inView) return
    const timer = setInterval(() => setStep((s) => (s + 1) % STEPS), interval)
    return () => clearInterval(timer)
  }, [reduced, inView, interval])
  return step
}

/**
 * The proctor's live dashboard, drawn with the dashboard's own seat cards, for an example session. It is a picture of the
 * product: nothing in it can be focused or clicked (inert), and screen readers get one sentence instead.
 */
export function LiveBoard({ step, className, compact = false }: { step: number; className?: string; compact?: boolean }) {
  const [now] = useState(() => Date.now())
  const seats = seatsAt(step, now)
  const writing = seats.filter((s) => s.status === 'IN_PROGRESS').length
  const attention = seats.filter((s) => s.level !== 'LOW' || s.status === 'CHECK_IN_WAITING').length
  return (
    <div className={cn('bg-background', className)}>
      <p className="sr-only">An example live dashboard: six candidates, one of them flagged in red because a phone was seen.</p>
      <div aria-hidden inert className={cn('space-y-3', compact ? 'p-3' : 'p-4 sm:p-5')}>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="min-w-0">
            <p className="truncate text-sm font-semibold">Data structures in Java: midterm</p>
            <p className="text-xs text-muted-foreground">Group A, 1 h 24 min left</p>
          </div>
          <span className="inline-flex h-6 items-center gap-1.5 rounded-full bg-success/12 px-2.5 text-xs font-medium text-success">
            <span className="size-1.5 rounded-full bg-success" /> Live
          </span>
        </div>
        <div className="grid grid-cols-3 gap-px overflow-hidden rounded-lg bg-border text-center shadow-sheet">
          <Figure label="Writing" value={writing} />
          <Figure label="Need attention" value={attention} tone={attention > 1 ? 'text-destructive' : undefined} />
          <Figure label="Finished" value={0} />
        </div>
        <div className={cn('grid gap-2', compact ? 'grid-cols-2' : 'grid-cols-2 sm:grid-cols-3')}>
          {seats.map((seat) => (
            <div key={seat.attemptId} className="[&>button]:min-h-24 [&>button]:w-full">
              <SeatCard seat={seat} now={now} onOpen={() => undefined} />
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}

function Figure({ label, value, tone }: { label: string; value: number; tone?: string }) {
  return (
    <div className="bg-card px-2 py-2">
      <p className={cn('text-lg leading-tight font-semibold tabular-nums transition-colors duration-500', tone)}>{value}</p>
      <p className="truncate text-[0.6875rem] text-muted-foreground">{label}</p>
    </div>
  )
}
