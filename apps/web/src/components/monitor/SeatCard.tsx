import { cn } from '@proctorlab/ui/lib/utils'
import type { Seat } from '@/api/queries'
import { EVENT_LABELS, timeAgo } from '@/components/format'
import { isRunning, LEVEL_STYLE, phoneStep, SEAT_STATUS } from './risk'

/** One candidate on the seating plan: status, connection, risk colour and the latest flag. */
export function SeatCard({ seat, now, onOpen }: { seat: Seat; now: number; onOpen: () => void }) {
  const style = LEVEL_STYLE[seat.level]
  const running = isRunning(seat)
  return (
    <button type="button" onClick={onOpen} disabled={!seat.attemptId}
      data-seat={seat.attemptId ?? seat.email} data-level={seat.level}
      className={cn('relative flex min-h-28 flex-col gap-1.5 overflow-hidden rounded-xl p-3.5 pl-5 text-left transition-colors',
        seat.attemptId
          ? cn('bg-card shadow-sheet hover:bg-accent/60', style.card)
          : 'cursor-default border border-dashed text-muted-foreground')}>
      {seat.attemptId && <span aria-hidden className={cn('absolute inset-y-0 left-0 w-1.5', style.edge)} />}
      <div className="flex w-full items-start justify-between gap-2">
        <p className="min-w-0 truncate font-medium">{seat.name ?? seat.email}</p>
        {seat.attemptId && (
          <span className={cn('shrink-0 rounded-md px-1.5 py-0.5 text-xs font-semibold tabular-nums', style.badge)}
            title={`${style.label}: score ${seat.risk}`} aria-label={`${style.label}, score ${seat.risk}`}>
            {seat.risk}
          </span>
        )}
      </div>
      <p className="flex items-center gap-1.5 text-sm text-muted-foreground">
        {running && (
          <span className={cn('size-2 shrink-0 rounded-full', seat.online ? 'bg-success' : 'bg-destructive')}
            title={seat.online ? 'Secure Client connected' : 'Secure Client silent'} />
        )}
        {SEAT_STATUS[seat.status]}
      </p>
      {seat.phone && (
        <p data-phone-step className={cn('text-xs', seat.phone.toRetake ? 'text-warning' : 'text-muted-foreground')}>{phoneStep(seat.phone)}</p>
      )}
      {seat.lastFlag && (
        <p className="mt-auto pt-1 text-xs">
          <span className="font-medium">{EVENT_LABELS[seat.lastFlag.type] ?? seat.lastFlag.type}</span>
          <span className="text-muted-foreground">, {timeAgo(seat.lastFlag.receivedAt, now)}{seat.flags > 1 ? ` (${seat.flags} flags)` : ''}</span>
        </p>
      )}
    </button>
  )
}
