import { cn } from '@proctorlab/ui/lib/utils'
import type { Alert } from '@/api/queries'
import { EVENT_LABELS, timeAgo } from '@/components/format'

/** The latest orange and red flags of the session, newest first, with their photos. */
export function AlertPanel({ alerts, now, onOpen }: { alerts: Alert[]; now: number; onOpen: (attemptId: string) => void }) {
  if (alerts.length === 0) {
    return <p className="rounded-xl border border-dashed p-4 text-center text-sm text-muted-foreground">No flags yet.</p>
  }
  return (
    <ul className="space-y-2" aria-label="Alerts">
      {alerts.map((alert) => (
        <li key={alert.eventId}>
          <button type="button" onClick={() => onOpen(alert.attemptId)} data-alert={alert.type}
            className={cn('flex w-full gap-3 rounded-lg border bg-card p-2 text-left hover:bg-accent', alert.review === 'DISMISSED' && 'opacity-50')}>
            {alert.evidenceUrl
              ? <img src={alert.evidenceUrl} alt="" className="h-12 w-16 shrink-0 rounded object-cover" />
              : <div className="h-12 w-16 shrink-0 rounded bg-muted" />}
            <div className="min-w-0 text-sm">
              <p className={cn('font-medium', alert.severity === 'HIGH' ? 'text-destructive' : 'text-amber-600 dark:text-amber-400')}>
                {EVENT_LABELS[alert.type] ?? alert.type}
              </p>
              <p className="truncate text-xs text-muted-foreground">{alert.candidate} · {timeAgo(alert.receivedAt, now)}
                {alert.review !== 'PENDING' && ` · ${alert.review.toLowerCase()}`}</p>
            </div>
          </button>
        </li>
      ))}
    </ul>
  )
}
