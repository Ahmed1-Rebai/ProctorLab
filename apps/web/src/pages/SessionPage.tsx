import { ChevronLeftIcon, CopyIcon, RadarIcon, Trash2Icon } from 'lucide-react'
import { Link, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { useDeleteSession, useSession } from '@/api/queries'
import { ConfirmDelete } from '@/components/exam/ConfirmDelete'
import { formatDateTime, formatDuration, formatPoints, plural, SESSION_STATUS } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { CheckInReviews } from '@/components/session/CheckInReviews'
import { InviteCandidates } from '@/components/session/InviteCandidates'
import { ResultsTable } from '@/components/session/ResultsTable'
import { Workspaces } from '@/components/session/Workspaces'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@proctorlab/ui/components/card'
import { Skeleton } from '@proctorlab/ui/components/skeleton'

export function SessionPage() {
  const { sessionId = '' } = useParams()
  const navigate = useNavigate()
  const { data: session, error, isPending } = useSession(sessionId)
  const deleteSession = useDeleteSession(session?.examId ?? '')

  if (isPending) return <Skeleton className="h-64 w-full" />
  if (error) {
    return (
      <div className="space-y-4">
        <ProblemMessage error={error} />
        <Button asChild variant="outline"><Link to="/exams">Back to exams</Link></Button>
      </div>
    )
  }

  async function copyCode() {
    try {
      await navigator.clipboard.writeText(session!.accessCode)
      toast.success('Access code copied')
    } catch {
      toast.error('Copy failed: select the code and copy it by hand.')
    }
  }

  const status = SESSION_STATUS[session.status]
  return (
    <div className="space-y-8">
      <Link to={`/exams/${session.examId}`} className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
        <ChevronLeftIcon className="size-4" /> {session.examTitle}
      </Link>

      <header className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-2">
          <div className="flex items-center gap-3">
            <h1 className="text-2xl font-semibold tracking-tight">{session.title}</h1>
            <Badge variant={status.variant}>{status.label}</Badge>
          </div>
          <p className="text-sm text-muted-foreground">
            Opens {formatDateTime(session.startsAt)} · Closes {formatDateTime(session.endsAt)}
          </p>
          <p className="text-sm text-muted-foreground">
            {formatDuration(session.durationMinutes)} per candidate · {plural(session.questionCount, 'question')} · {formatPoints(session.maxScore)}
          </p>
        </div>
        <div className="flex gap-2">
        <Button asChild><Link to={`/sessions/${session.id}/monitor`}><RadarIcon /> Live dashboard</Link></Button>
        <ConfirmDelete title={`Delete “${session.title}”?`}
          description="Candidates will no longer be able to start. Sessions that candidates have started cannot be deleted."
          onConfirm={() => deleteSession.mutate(session.id, {
            onSuccess: () => { toast.success('Session deleted'); navigate(`/exams/${session.examId}`) },
            onError: (e) => toast.error(e.message),
          })}>
          <Button variant="outline" className="text-destructive"><Trash2Icon /> Delete</Button>
        </ConfirmDelete>
        </div>
      </header>

      <div className="grid gap-6 lg:grid-cols-[1fr_2fr]">
        <Card>
          <CardHeader>
            <CardTitle>Access code</CardTitle>
            <CardDescription>Read it out when candidates are ready to start.</CardDescription>
          </CardHeader>
          <CardContent className="flex items-center gap-3">
            <span className="font-mono text-4xl font-semibold tracking-[0.3em] select-all">{session.accessCode}</span>
            <Button variant="ghost" size="icon" aria-label="Copy the access code" onClick={copyCode}><CopyIcon /></Button>
          </CardContent>
        </Card>
        <Card>
          <CardContent>
            <InviteCandidates sessionId={session.id} />
          </CardContent>
        </Card>
      </div>

      <Workspaces sessionId={session.id} live={session.status !== 'CLOSED'} canPrewarm={session.status !== 'CLOSED'} />

      <CheckInReviews sessionId={session.id} live={session.status === 'OPEN'} />

      <section className="space-y-4">
        <h2 className="text-lg font-semibold">Candidates and results</h2>
        <ResultsTable sessionId={session.id} live={session.status === 'OPEN'}
          fileName={`results-${session.title.toLowerCase().replace(/[^a-z0-9]+/g, '-')}.csv`} />
      </section>
    </div>
  )
}
