import { CalendarPlusIcon } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { toast } from 'sonner'
import { useExamEstimate, useScheduleSession } from '@/api/queries'
import { formatMoney, QuoteSummary } from '@/components/billing/QuoteSummary'
import { fromLocalInput, toLocalInput } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@proctorlab/ui/components/dialog'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'

type Props = { examId: string; examTitle: string; durationMinutes: number; disabled: boolean }

/** Schedules a session: a window during which invited candidates can start the exam. */
export function ScheduleSessionDialog({ examId, examTitle, durationMinutes, disabled }: Props) {
  const navigate = useNavigate()
  const schedule = useScheduleSession(examId)
  const [open, setOpen] = useState(false)
  const [title, setTitle] = useState('')
  const [opens, setOpens] = useState('')
  const [closes, setCloses] = useState('')
  const [candidates, setCandidates] = useState(30)
  const estimate = useExamEstimate(examId, candidates, open)

  function reset() {
    const start = new Date(Math.ceil(Date.now() / 300_000) * 300_000) // next 5-minute mark
    setTitle('')
    setOpens(toLocalInput(start))
    setCloses(toLocalInput(new Date(start.getTime() + (durationMinutes + 30) * 60_000)))
    schedule.reset()
  }

  function submit(event: FormEvent) {
    event.preventDefault()
    schedule.mutate(
      { title: title.trim() || null, startsAt: fromLocalInput(opens), endsAt: fromLocalInput(closes) },
      {
        onSuccess: (session) => {
          toast.success('Session scheduled')
          setOpen(false)
          navigate(`/sessions/${session.id}`)
        },
      },
    )
  }

  return (
    <Dialog open={open} onOpenChange={(next) => { if (next) reset(); setOpen(next) }}>
      <DialogTrigger asChild>
        <Button disabled={disabled}><CalendarPlusIcon /> Schedule session</Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={submit} className="space-y-5">
          <DialogHeader>
            <DialogTitle>Schedule a session</DialogTitle>
            <DialogDescription>
              Candidates can start any time while the session is open and get {durationMinutes} minutes, never past its
              closing time. The questions are copied now: later edits to the exam will not affect this session.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="session-title">Name</Label>
            <Input id="session-title" value={title} maxLength={200} placeholder={examTitle}
              onChange={(e) => setTitle(e.target.value)} />
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-2">
              <Label htmlFor="session-opens">Opens</Label>
              <Input id="session-opens" type="datetime-local" value={opens} required onChange={(e) => setOpens(e.target.value)} />
            </div>
            <div className="space-y-2">
              <Label htmlFor="session-closes">Closes</Label>
              <Input id="session-closes" type="datetime-local" value={closes} required onChange={(e) => setCloses(e.target.value)} />
            </div>
          </div>
          <div className="space-y-3 rounded-lg border bg-muted/30 p-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <Label htmlFor="session-candidates" className="font-medium">Price for</Label>
              <div className="flex items-center gap-2">
                <Input id="session-candidates" type="number" min={1} max={100000} value={candidates} className="h-8 w-24 tabular-nums"
                  onChange={(e) => setCandidates(Math.max(1, Math.round(Number(e.target.value)) || 1))} />
                <span className="text-sm text-muted-foreground">candidates</span>
              </div>
            </div>
            {estimate.data && (estimate.data.plan === 'CONTRACT' ? (
              <p className="text-sm text-muted-foreground">Included in your organization's contract: nothing to pay here.</p>
            ) : (
              <>
                <QuoteSummary quote={estimate.data.quote} compact />
                <p className="text-xs text-muted-foreground">
                  {estimate.data.firstSession ? 'Your first session: up to 30 candidates are free. ' : ''}
                  You pay for the candidates you invite, before the session opens ({formatMoney(Number(estimate.data.quote.perCandidate), estimate.data.quote.currency)} per candidate before discounts).
                </p>
              </>
            ))}
          </div>
          <ProblemMessage error={schedule.error} />
          <DialogFooter>
            <Button type="button" variant="outline" onClick={() => setOpen(false)}>Cancel</Button>
            <Button type="submit" disabled={schedule.isPending}>{schedule.isPending ? 'Scheduling…' : 'Schedule'}</Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
