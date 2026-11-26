import { PlayIcon } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { useStartAttempt, type MySession } from '@/api/queries'
import { formatDuration } from '@/components/format'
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

/** Asks for the access code read out by the proctor, then starts the attempt. */
export function StartExamDialog({ session }: { session: MySession }) {
  const navigate = useNavigate()
  const start = useStartAttempt()
  const [code, setCode] = useState('')

  function submit(event: FormEvent) {
    event.preventDefault()
    start.mutate({ sessionId: session.sessionId, accessCode: code.trim() }, {
      onSuccess: (attempt) => navigate(`/attempts/${attempt.id}`),
    })
  }

  return (
    <Dialog onOpenChange={() => { setCode(''); start.reset() }}>
      <DialogTrigger asChild>
        <Button size="lg"><PlayIcon /> Start</Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={submit} className="space-y-5">
          <DialogHeader>
            <DialogTitle>Start “{session.title}”</DialogTitle>
            <DialogDescription>
              You will have {formatDuration(session.durationMinutes)} from the moment you start. The timer keeps
              running if you close the page.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="access-code">Access code</Label>
            <Input id="access-code" value={code} onChange={(e) => setCode(e.target.value.toUpperCase())}
              placeholder="Given by your proctor" maxLength={20} autoFocus autoComplete="off"
              className="font-mono text-lg tracking-widest" required />
          </div>
          <ProblemMessage error={start.error} />
          <DialogFooter>
            <Button type="submit" disabled={start.isPending || code.trim() === ''}>
              {start.isPending ? 'Starting…' : 'Start the exam'}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
