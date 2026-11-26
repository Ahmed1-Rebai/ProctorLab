import { EmptyState } from '@proctorlab/ui/components/EmptyState'
import { cn } from '@proctorlab/ui/lib/utils'
import type { Alert } from '@/api/queries'
import { EVENT_LABELS, timeAgo } from '@/components/format'

/** The latest orange and red flags of the session, newest first, with their photos. */
export function AlertPanel({ alerts, now, onOpen }: { alerts: Alert[]; now: number; onOpen: (attemptId: string) => void }) {
  if (alerts.length === 0) {
    return <EmptyState compact title="No flags">Orange and red flags appear here as they happen, with their photo.</EmptyState>
  }
  return (
    <ul className="space-y-2" aria-label="Alerts">
      {alerts.map((alert) => (
        <li key={alert.eventId}>
          <button type="button" onClick={() => onOpen(alert.attemptId)} data-alert={alert.type}
            className={cn('flex w-full gap-3 rounded-lg bg-card p-2 text-left shadow-sheet transition-colors hover:bg-accent/60', alert.review === 'DISMISSED' && 'opacity-50')}>
            {alert.evidenceUrl
              ? <img src={alert.evidenceUrl} alt="" className="h-12 w-16 shrink-0 rounded object-cover" />
              : <div className="h-12 w-16 shrink-0 rounded bg-muted" />}
            <div className="min-w-0 text-sm">
              <p className={cn('font-medium', alert.severity === 'HIGH' ? 'text-destructive' : 'text-warning')}>
                {EVENT_LABELS[alert.type] ?? alert.type}
              </p>
              <p className="truncate text-xs text-muted-foreground">{alert.candidate}, {timeAgo(alert.receivedAt, now)}
                {alert.review !== 'PENDING' && `, ${alert.review.toLowerCase()}`}</p>
            </div>
          </button>
        </li>
      ))}
    </ul>
  )
}
