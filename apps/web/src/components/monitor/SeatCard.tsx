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
      className={cn('flex min-h-32 flex-col gap-2 rounded-xl border-2 bg-card p-3 text-left transition-colors hover:bg-accent disabled:cursor-default disabled:hover:bg-card',
        seat.attemptId ? style.ring : 'border-dashed opacity-70')}>
      <div className="flex w-full items-start justify-between gap-2">
        <div className="min-w-0">
          <p className="truncate font-medium">{seat.name ?? seat.email}</p>
          <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
            {running && (
              <span className={cn('size-2 rounded-full', seat.online ? 'bg-success' : 'bg-destructive')}
                title={seat.online ? 'Secure Client connected' : 'Secure Client silent'} />
            )}
            {SEAT_STATUS[seat.status]}
          </p>
        </div>
        {seat.attemptId && <span className={cn('rounded-md px-1.5 py-0.5 text-xs font-semibold tabular-nums', style.badge)} title={style.label}>{seat.risk}</span>}
      </div>
      {seat.phone && (
        <p data-phone-step className={cn('text-xs', seat.phone.toRetake ? 'text-amber-600 dark:text-amber-400' : 'text-muted-foreground')}>{phoneStep(seat.phone)}</p>
      )}
      {seat.lastFlag && (
        <p className="mt-auto text-xs">
          <span className="font-medium">{EVENT_LABELS[seat.lastFlag.type] ?? seat.lastFlag.type}</span>
          <span className="text-muted-foreground"> · {timeAgo(seat.lastFlag.receivedAt, now)}{seat.flags > 1 ? ` · ${seat.flags} flags` : ''}</span>
        </p>
      )}
    </button>
  )
}
