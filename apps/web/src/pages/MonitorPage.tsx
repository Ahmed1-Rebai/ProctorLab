import { EmptyState } from '@proctorlab/ui/components/EmptyState'
import { Segmented } from '@proctorlab/ui/components/Segmented'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { Stat, StatRow } from '@proctorlab/ui/components/Stat'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { cn } from '@proctorlab/ui/lib/utils'
import { useEffect, useState } from 'react'
import { useParams } from 'react-router'
import { useLiveMonitor } from '@/api/live'
import { PageHeader } from '@/components/PageHeader'
import { useMe, useMonitor } from '@/api/queries'
import { isStaff } from '@/app/roles'
import { AlertPanel } from '@/components/monitor/AlertPanel'
import { byAttention, needsAttention } from '@/components/monitor/risk'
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
  const [view, setView] = useState<View>('all')
  const now = useNow()

  if (monitor.isPending) return <Skeleton className="h-96 w-full rounded-xl" />
  if (monitor.error) return <ProblemMessage error={monitor.error} />
  const { alerts, title, examTitle } = monitor.data
  const seats = onePerCandidate(monitor.data.seats)
  const count = (predicate: (s: (typeof seats)[number]) => boolean) => seats.filter(predicate).length
  const selected = seats.find((s) => s.attemptId === open)
  const sitting = (s: (typeof seats)[number]) => s.status === 'IN_PROGRESS'
  const checkingIn = (s: (typeof seats)[number]) => s.status === 'CHECKING_IN' || s.status === 'CHECK_IN_WAITING'
  const done = (s: (typeof seats)[number]) => s.status === 'SUBMITTED' || s.status === 'TERMINATED'
  const views: Record<View, (s: (typeof seats)[number]) => boolean> = { all: () => true, attention: needsAttention, sitting, done }
  const shown = seats.filter(views[view]).sort(byAttention)
  const attention = count(needsAttention)
  const staff = me !== undefined && isStaff(me)

  return (
    <div className="space-y-6">
      <PageHeader
        back={staff ? { to: `/sessions/${sessionId}`, label: title } : undefined}
        title="Live dashboard"
        description={`${examTitle}, ${title}`}
        actions={
          <span data-live={live} role="status" className={cn('inline-flex h-8 items-center gap-2 rounded-full px-3 text-sm font-medium',
            live ? 'bg-success/12 text-success' : 'bg-muted text-muted-foreground')}>
            <span className={cn('size-2 rounded-full', live ? 'animate-pulse bg-success' : 'bg-muted-foreground')} />
            {live ? 'Live' : 'Connecting…'}
          </span>
        }
      />

      <StatRow>
        <Stat label="Taking the exam" value={count(sitting)} />
        <Stat label="Checking in" value={count(checkingIn)} />
        <Stat label="Need your attention" value={attention} tone={attention > 0 ? 'destructive' : 'default'}
          hint={attention > 0 ? 'amber or red, or a check-in to review' : 'nobody right now'} />
        <Stat label="Finished" value={count(done)} hint={`of ${seats.length} invited`} />
      </StatRow>

      <CheckInReviews sessionId={sessionId} live />

      <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_320px]">
        <section aria-label="Seating plan" className="min-w-0 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <Segmented label="Which candidates" value={view} onChange={setView} options={[
              { value: 'all', label: 'Everyone', count: seats.length },
              { value: 'attention', label: 'Need attention', count: attention },
              { value: 'sitting', label: 'Taking the exam', count: count(sitting) },
              { value: 'done', label: 'Finished', count: count(done) },
            ]} />
            <p className="flex items-center gap-3 text-xs text-muted-foreground" aria-label="What the colours mean">
              <span className="inline-flex items-center gap-1.5"><span className="size-2 rounded-full bg-success" /> fine</span>
              <span className="inline-flex items-center gap-1.5"><span className="size-2 rounded-full bg-warning" /> look</span>
              <span className="inline-flex items-center gap-1.5"><span className="size-2 rounded-full bg-destructive" /> act</span>
            </p>
          </div>
          {shown.length === 0 ? (
            <EmptyState compact title={view === 'attention' ? 'Nobody needs you right now' : 'No candidate here'}>
              {view === 'attention' ? 'Seats turn amber or red when something is flagged.' : 'Choose another view above.'}
            </EmptyState>
          ) : (
            <div className="grid content-start gap-3 sm:grid-cols-2 xl:grid-cols-3">
              {shown.map((seat, index) => <SeatCard key={seat.attemptId ?? `${seat.email}-${index}`} seat={seat} now={now} onOpen={() => setOpen(seat.attemptId ?? undefined)} />)}
            </div>
          )}
        </section>
        <aside className="min-w-0 space-y-3 lg:sticky lg:top-20 lg:self-start">
          <h2 className="type-heading">Flags</h2>
          <AlertPanel alerts={alerts} now={now} onOpen={setOpen} />
        </aside>
      </div>
      <SeatDetails sessionId={sessionId} seat={selected} onClose={() => setOpen(undefined)} />
    </div>
  )
}

type View = 'all' | 'attention' | 'sitting' | 'done'

/**
 * One seat per invited email. The API seats a candidate once per account with that email, so someone who signed up
 * twice would fill several seats: keep the one that has an attempt.
 */
function onePerCandidate<T extends { email: string; attemptId?: string | null }>(seats: T[]): T[] {
  const byEmail = new Map<string, T>()
  for (const seat of seats) {
    const known = byEmail.get(seat.email)
    if (!known || (!known.attemptId && seat.attemptId)) byEmail.set(seat.email, seat)
  }
  return [...byEmail.values()]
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
