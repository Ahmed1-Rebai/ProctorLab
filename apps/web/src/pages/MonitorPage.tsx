import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { cn } from '@proctorlab/ui/lib/utils'
import { useEffect, useState } from 'react'
import { useParams } from 'react-router'
import { useLiveMonitor } from '@/api/live'
import { PageHeader } from '@/components/PageHeader'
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
      <PageHeader
        back={me && isStaff(me) ? { to: `/sessions/${sessionId}`, label: title } : undefined}
        title="Live dashboard"
        description={me && isStaff(me) ? undefined : `${examTitle}, ${title}`}
        meta={<>
          <span><strong className="font-semibold text-foreground tabular-nums">{count((s) => s.status === 'IN_PROGRESS')}</strong> taking the exam</span>
          <span><strong className="font-semibold text-foreground tabular-nums">{count((s) => s.status === 'CHECKING_IN' || s.status === 'CHECK_IN_WAITING')}</strong> checking in</span>
          <span><strong className="font-semibold text-destructive tabular-nums">{count((s) => s.level === 'HIGH')}</strong> red</span>
          <span><strong className="font-semibold text-foreground tabular-nums">{count((s) => s.status === 'SUBMITTED' || s.status === 'TERMINATED')}</strong> finished</span>
        </>}
        actions={
          <span data-live={live} className={cn('inline-flex items-center gap-2 rounded-full border bg-card px-3 py-1 text-xs font-medium',
            live ? 'text-success' : 'text-muted-foreground')}>
            <span className={cn('size-2 rounded-full', live ? 'animate-pulse bg-success' : 'bg-muted-foreground')} />
            {live ? 'Live' : 'Connecting…'}
          </span>
        }
      />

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
