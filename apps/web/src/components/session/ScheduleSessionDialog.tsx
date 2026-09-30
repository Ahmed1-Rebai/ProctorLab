import { CalendarPlusIcon } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { toast } from 'sonner'
import { useScheduleSession } from '@/api/queries'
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
