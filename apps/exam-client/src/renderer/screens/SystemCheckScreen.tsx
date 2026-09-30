import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@proctorlab/ui/components/card'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { formatDateTime, formatDuration, plural } from '@proctorlab/ui/lib/format'
import { cn } from '@proctorlab/ui/lib/utils'
import { CheckCircle2Icon, CircleXIcon, LoaderIcon, PlayIcon, RefreshCwIcon, VideoOffIcon } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { checkItems, deviceReport, type CheckItem, type DeviceReport } from '../../shared/system-check'
import { useMediaCheck } from '../media'
import { useClientSession, useStartFromClient, useSystemFacts } from '../queries'

/** The session, the system check (run again every few seconds), then the access code. The check-in comes next. */
export function SystemCheckScreen({ onStarted }: { onStarted: (attemptId: string) => void }) {
  const client = useClientSession()
  const system = useSystemFacts()
  const media = useMediaCheck()

  // Already submitted: go straight to the result.
  const submittedAttempt = client.data?.session.attemptStatus === 'SUBMITTED' ? client.data.session.attemptId : null
  useEffect(() => {
    if (submittedAttempt) onStarted(submittedAttempt)
  }, [submittedAttempt, onStarted])

  if (client.isPending) return <Skeleton className="h-96 w-full" />
  if (client.error) return <ProblemMessage error={client.error} />
  const { session, candidateName, candidateEmail, blockedApps } = client.data
  const report = system.data && media.facts ? deviceReport(system.data, media.facts, blockedApps) : undefined
  const items = report ? checkItems(report) : undefined
  const ready = items !== undefined && items.every((item) => item.ok)
  const resumeId = session.attemptStatus === 'IN_PROGRESS' || session.attemptStatus === 'CHECKING_IN' ? session.attemptId : null

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div className="space-y-1">
          <p className="text-sm text-muted-foreground">{candidateName} · {candidateEmail}</p>
          <h1 className="text-2xl font-semibold">{session.title}</h1>
          <p className="text-sm text-muted-foreground">
            {formatDuration(session.durationMinutes)} · {plural(session.questionCount, 'question')} · open until {formatDateTime(session.endsAt)}
          </p>
        </div>
        {session.attemptStatus === 'IN_PROGRESS' && <Badge variant="secondary">Started: your timer is running</Badge>}
        {session.attemptStatus === 'CHECKING_IN' && <Badge variant="secondary">Check-in started</Badge>}
      </div>

      <div className="grid gap-6 md:grid-cols-[1fr_320px]">
        <Card>
          <CardHeader>
            <CardTitle>System check</CardTitle>
            <CardDescription>Your computer is checked again every few seconds. Fix what is marked in red.</CardDescription>
          </CardHeader>
          <CardContent>
            {items ? (
              <ul className="divide-y" aria-label="System check">
                {items.map((item) => <CheckRow key={item.id} item={item} />)}
              </ul>
            ) : (
              <p className="flex items-center gap-2 py-6 text-sm text-muted-foreground"><LoaderIcon className="size-4 animate-spin" /> Checking your computer…</p>
            )}
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Camera</CardTitle>
            <CardDescription>Make sure your face is well lit and centred.</CardDescription>
          </CardHeader>
          <CardContent className="space-y-3">
            <CameraPreview stream={media.preview} />
            <Button variant="outline" size="sm" className="w-full" onClick={media.recheck}><RefreshCwIcon /> Check the camera and microphone again</Button>
          </CardContent>
        </Card>
      </div>

      {session.sessionStatus !== 'OPEN' ? (
        <p className="rounded-xl border bg-card p-4 text-sm">
          {session.sessionStatus === 'SCHEDULED'
            ? `This session opens at ${formatDateTime(session.startsAt)}. Keep this window open.`
            : 'This session is closed.'}
        </p>
      ) : resumeId ? (
        <ResumePanel ready={ready} onResume={() => onStarted(resumeId)} />
      ) : (
        <StartPanel ready={ready} report={report} onStarted={onStarted} />
      )}
    </div>
  )
}

function CheckRow({ item }: { item: CheckItem }) {
  return (
    <li className="flex gap-3 py-3" data-check={item.id} data-ok={item.ok}>
      {item.ok
        ? <CheckCircle2Icon className="mt-0.5 size-5 shrink-0 text-success" aria-label="Passed" />
        : <CircleXIcon className="mt-0.5 size-5 shrink-0 text-destructive" aria-label="Failed" />}
      <div className="min-w-0 flex-1 space-y-0.5">
        <div className="flex flex-wrap items-baseline justify-between gap-2">
          <p className="font-medium">{item.label}</p>
          <p className={cn('text-sm', item.ok ? 'text-muted-foreground' : 'font-medium text-destructive')}>{item.found}</p>
        </div>
        {!item.ok && <p className="text-sm text-muted-foreground">{item.fix}</p>}
      </div>
    </li>
  )
}

function CameraPreview({ stream }: { stream: MediaStream | undefined }) {
  const video = useRef<HTMLVideoElement>(null)
  useEffect(() => {
    if (video.current) video.current.srcObject = stream ?? null
  }, [stream])
  if (!stream) {
    return (
      <div className="grid aspect-video place-items-center rounded-lg bg-muted text-muted-foreground">
        <VideoOffIcon className="size-8" />
      </div>
    )
  }
  // Mirrored, like a mirror: moving right moves right on screen.
  return <video ref={video} autoPlay muted playsInline className="aspect-video w-full -scale-x-100 rounded-lg bg-black object-cover" />
}

function StartPanel({ ready, report, onStarted }: { ready: boolean; report: DeviceReport | undefined; onStarted: (attemptId: string) => void }) {
  const start = useStartFromClient()
  const [code, setCode] = useState('')

  function submit(event: FormEvent) {
    event.preventDefault()
    if (!report) return
    start.mutate({ accessCode: code.trim(), systemCheck: report }, { onSuccess: (attempt) => onStarted(attempt.id) })
  }

  return (
    <Card>
      <CardContent>
        <form onSubmit={submit} className="flex flex-wrap items-end gap-4">
          <div className="min-w-56 flex-1 space-y-2">
            <Label htmlFor="access-code">Access code</Label>
            <Input id="access-code" value={code} onChange={(e) => setCode(e.target.value.toUpperCase())}
              placeholder="Given by your proctor" maxLength={20} autoComplete="off" disabled={!ready}
              className="font-mono text-lg tracking-widest" />
          </div>
          <Button type="submit" size="lg" disabled={!ready || start.isPending || code.trim() === ''}>
            <PlayIcon /> {start.isPending ? 'Starting…' : 'Start the exam'}
          </Button>
        </form>
        {!ready && <p className="mt-3 text-sm text-muted-foreground">You can start once every check has passed.</p>}
        {start.error && <div className="mt-4"><ProblemMessage error={start.error} /></div>}
      </CardContent>
    </Card>
  )
}

function ResumePanel({ ready, onResume }: { ready: boolean; onResume: () => void }) {
  return (
    <Card>
      <CardContent className="flex flex-wrap items-center justify-between gap-4">
        <p className="text-sm text-muted-foreground">
          {ready ? 'Your answers are saved. Continue where you left off.' : 'You can continue once every check has passed.'}
        </p>
        <Button size="lg" disabled={!ready} onClick={onResume}><PlayIcon /> Continue the exam</Button>
      </CardContent>
    </Card>
  )
}
