import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@proctorlab/ui/components/sheet'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { Textarea } from '@proctorlab/ui/components/textarea'
import { cn } from '@proctorlab/ui/lib/utils'
import { BanIcon, CheckIcon, MessageSquareIcon, TriangleAlertIcon, XIcon } from 'lucide-react'
import { useState } from 'react'
import { toast } from 'sonner'
import { useProctorActions, useTimeline, type EventView, type Seat } from '@/api/queries'
import { ConfirmDelete } from '@/components/exam/ConfirmDelete'
import { EVENT_LABELS, formatDateTime } from '@/components/format'
import { isRunning, LEVEL_STYLE, SEAT_STATUS } from './risk'

/** One candidate: write to them, warn them or end the attempt, and review each flag of the timeline. */
export function SeatDetails({ sessionId, seat, onClose }: { sessionId: string; seat: Seat | undefined; onClose: () => void }) {
  return (
    <Sheet open={seat !== undefined} onOpenChange={(open) => { if (!open) onClose() }}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-xl">
        {seat && <Details sessionId={sessionId} seat={seat} />}
      </SheetContent>
    </Sheet>
  )
}

function Details({ sessionId, seat }: { sessionId: string; seat: Seat }) {
  const timeline = useTimeline(seat.attemptId ?? undefined)
  const actions = useProctorActions(sessionId, seat.attemptId ?? undefined)
  const [text, setText] = useState('')
  const style = LEVEL_STYLE[seat.level]

  function send(kind: 'MESSAGE' | 'WARNING') {
    actions.message.mutate({ kind, text: text.trim() }, {
      onSuccess: () => { setText(''); toast.success(kind === 'WARNING' ? 'Warning sent' : 'Message sent') },
      onError: (e) => toast.error(e.message),
    })
  }

  return (
    <div className="space-y-6 p-4">
      <SheetHeader className="p-0">
        <SheetTitle>{seat.name ?? seat.email}</SheetTitle>
        <SheetDescription>
          {seat.email} · {SEAT_STATUS[seat.status]}
          {seat.deadline && ` · until ${formatDateTime(seat.deadline)}`}
        </SheetDescription>
        <div><span className={cn('rounded-md px-2 py-0.5 text-xs font-semibold', style.badge)}>{style.label}: {seat.risk}</span></div>
      </SheetHeader>

      {isRunning(seat) && (
        <section className="space-y-2" aria-label="Actions">
          <Textarea value={text} onChange={(e) => setText(e.target.value)} maxLength={1000} rows={2}
            placeholder="Write to the candidate (shown in their Secure Client)" aria-label="Message" />
          <div className="flex flex-wrap gap-2">
            <Button size="sm" variant="outline" disabled={!text.trim() || actions.message.isPending} onClick={() => send('MESSAGE')}>
              <MessageSquareIcon /> Send
            </Button>
            <Button size="sm" variant="outline" className="text-amber-700 dark:text-amber-400" disabled={!text.trim() || actions.message.isPending}
              onClick={() => send('WARNING')}>
              <TriangleAlertIcon /> Warn
            </Button>
            <ConfirmDelete title="End this attempt?" confirmLabel="End the attempt" cancelLabel="Cancel"
              description={text.trim() ? `The candidate will see: “${text.trim()}”. Their saved answers are graded.` : 'Write the reason above first: the candidate sees it.'}
              onConfirm={() => actions.terminate.mutate(text.trim(), {
                onSuccess: () => { setText(''); toast.success('Attempt ended') },
                onError: (e) => toast.error(e.message),
              })}>
              <Button size="sm" variant="outline" className="ml-auto text-destructive" disabled={!text.trim()}><BanIcon /> End attempt</Button>
            </ConfirmDelete>
          </div>
        </section>
      )}

      <section className="space-y-3" aria-label="Timeline">
        <h3 className="font-medium">Timeline</h3>
        {timeline.isPending && <Skeleton className="h-40 w-full" />}
        {timeline.error && <ProblemMessage error={timeline.error} />}
        {timeline.data?.length === 0 && <p className="text-sm text-muted-foreground">Nothing recorded yet.</p>}
        <ol className="space-y-3">
          {[...(timeline.data ?? [])].reverse().map((event) => (
            <TimelineItem key={event.id} event={event} review={(status) => actions.review.mutate({ eventId: event.id, status }, {
              onError: (e) => toast.error(e.message),
            })} />
          ))}
        </ol>
      </section>
    </div>
  )
}

function TimelineItem({ event, review }: { event: EventView; review: (status: 'CONFIRMED' | 'DISMISSED') => void }) {
  const flag = event.severity === 'HIGH' || event.severity === 'MEDIUM'
  const details = Object.entries(event.data).filter(([key]) => key !== 'since').map(([key, value]) => `${key}: ${Array.isArray(value) ? value.join(', ') : value}`)
  return (
    <li data-event={event.type} data-review={event.review} className={cn('space-y-2 rounded-lg border p-3', event.review === 'DISMISSED' && 'opacity-60')}>
      <div className="flex items-start justify-between gap-2">
        <div>
          <p className={cn('text-sm font-medium', event.severity === 'HIGH' && 'text-destructive', event.severity === 'MEDIUM' && 'text-amber-600 dark:text-amber-400')}>
            {EVENT_LABELS[event.type] ?? event.type}
          </p>
          <p className="text-xs text-muted-foreground">{formatDateTime(event.occurredAt)}{details.length > 0 && ` · ${details.join(' · ')}`}</p>
        </div>
        {event.review !== 'PENDING' && <Badge variant="outline">{event.review === 'CONFIRMED' ? 'Confirmed' : 'Dismissed'}</Badge>}
      </div>
      {event.evidenceUrl && <img src={event.evidenceUrl} alt={`Photo: ${EVENT_LABELS[event.type] ?? event.type}`} className="w-full rounded-md" />}
      {flag && event.review === 'PENDING' && (
        <div className="flex gap-2">
          <Button size="sm" variant="outline" onClick={() => review('CONFIRMED')}><CheckIcon /> Confirm</Button>
          <Button size="sm" variant="ghost" onClick={() => review('DISMISSED')}><XIcon /> Dismiss</Button>
        </div>
      )}
    </li>
  )
}
