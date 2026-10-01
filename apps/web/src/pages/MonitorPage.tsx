import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { cn } from '@proctorlab/ui/lib/utils'
import { ChevronLeftIcon } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { useLiveMonitor } from '@/api/live'
import { useMe, useMonitor } from '@/api/queries'
import { isStaff } from '@/app/roles'
import { AlertPanel } from '@/components/monitor/AlertPanel'
import { SeatCard } from '@/components/monitor/SeatCard'
import { SeatDetails } from '@/components/monitor/SeatDetails'
import { CheckInReviews } from '@/components/session/CheckInReviews'

/** The live proctor dashboard: every candidate at a glance, the latest flags, and the actions. */
export function MonitorPage() {
  const { sessionId = '' } = useParams()
  const { data: me } = useMe()
  const monitor = useMonitor(sessionId)
  const live = useLiveMonitor(sessionId)
  const [open, setOpen] = useState<string>()
  const now = useNow()

  if (monitor.isPending) return <Skeleton className="h-96 w-full" />
  if (monitor.error) return <ProblemMessage error={monitor.error} />
  const { seats, alerts, title, examTitle } = monitor.data
  const count = (predicate: (s: (typeof seats)[number]) => boolean) => seats.filter(predicate).length
  const selected = seats.find((s) => s.attemptId === open)

  return (
    <div className="space-y-6">
      {me && isStaff(me) ? (
        <Link to={`/sessions/${sessionId}`} className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
          <ChevronLeftIcon className="size-4" /> {title}
        </Link>
      ) : (
        <p className="text-sm text-muted-foreground">{examTitle} · {title}</p>
      )}
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div className="space-y-1">
          <h1 className="text-2xl font-semibold tracking-tight">Live dashboard</h1>
          <p className="text-sm text-muted-foreground">
            {count((s) => s.status === 'IN_PROGRESS')} taking the exam · {count((s) => s.status === 'CHECKING_IN' || s.status === 'CHECK_IN_WAITING')} checking in ·{' '}
            {count((s) => s.level === 'HIGH')} red · {count((s) => s.status === 'SUBMITTED' || s.status === 'TERMINATED')} finished
          </p>
        </div>
        <span data-live={live} className={cn('inline-flex items-center gap-2 rounded-full border px-3 py-1 text-xs font-medium',
          live ? 'text-success' : 'text-muted-foreground')}>
          <span className={cn('size-2 rounded-full', live ? 'animate-pulse bg-success' : 'bg-muted-foreground')} />
          {live ? 'Live' : 'Connecting…'}
        </span>
      </header>

      <CheckInReviews sessionId={sessionId} live />

      <div className="grid gap-6 lg:grid-cols-[1fr_320px]">
        <section aria-label="Seating plan" className="grid content-start gap-3 sm:grid-cols-2 xl:grid-cols-3">
          {seats.map((seat) => <SeatCard key={seat.email} seat={seat} now={now} onOpen={() => setOpen(seat.attemptId ?? undefined)} />)}
        </section>
        <aside className="space-y-3">
          <h2 className="font-semibold">Alerts</h2>
          <AlertPanel alerts={alerts} now={now} onOpen={setOpen} />
        </aside>
      </div>
      <SeatDetails sessionId={sessionId} seat={selected} onClose={() => setOpen(undefined)} />
    </div>
  )
}

/** The time, every 15 s, for "3 min ago". */
function useNow() {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 15_000)
    return () => clearInterval(timer)
  }, [])
  return now
}
