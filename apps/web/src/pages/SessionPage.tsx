import { CalendarClockIcon, ClockIcon, CopyIcon, ListChecksIcon, RadarIcon, Trash2Icon } from 'lucide-react'
import { PageHeader } from '@/components/PageHeader'
import { Link, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { useDeleteSession, useExam, useSession } from '@/api/queries'
import { ConfirmDelete } from '@/components/exam/ConfirmDelete'
import { formatDateTime, formatDuration, formatPoints, plural, SESSION_STATUS } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { CheckInReviews } from '@/components/session/CheckInReviews'
import { SessionPayment } from '@/components/billing/SessionPayment'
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
  // The pass mark is the exam's (as certificates use it).
  const { data: exam } = useExam(session?.examId ?? '')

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
      <PageHeader
        back={{ to: `/exams/${session.examId}`, label: session.examTitle }}
        title={<span className="inline-flex flex-wrap items-center gap-3">{session.title} <Badge variant={status.variant}>{status.label}</Badge></span>}
        meta={<>
          <span className="inline-flex items-center gap-1.5"><CalendarClockIcon className="size-4" /> {formatDateTime(session.startsAt)} to {formatDateTime(session.endsAt)}</span>
          <span className="inline-flex items-center gap-1.5"><ClockIcon className="size-4" /> {formatDuration(session.durationMinutes)} per candidate</span>
          <span className="inline-flex items-center gap-1.5"><ListChecksIcon className="size-4" /> {plural(session.questionCount, 'question')}, {formatPoints(session.maxScore)}</span>
        </>}
        actions={<>
          <Button asChild><Link to={`/sessions/${session.id}/monitor`}><RadarIcon /> Live dashboard</Link></Button>
          <ConfirmDelete title={`Delete “${session.title}”?`}
            description="Candidates will no longer be able to start. Sessions that candidates have started cannot be deleted."
            onConfirm={() => deleteSession.mutate(session.id, {
              onSuccess: () => { toast.success('Session deleted'); navigate(`/exams/${session.examId}`) },
              onError: (e) => toast.error(e.message),
            })}>
            <Button variant="outline" className="text-destructive hover:text-destructive"><Trash2Icon /> Delete</Button>
          </ConfirmDelete>
        </>}
      />

      <SessionPayment sessionId={session.id} />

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
        <ResultsTable sessionId={session.id} live={session.status === 'OPEN'} passingScore={exam?.result.passingScore ?? undefined}
          fileName={`results-${session.title.toLowerCase().replace(/[^a-z0-9]+/g, '-')}.csv`} />
      </section>
    </div>
  )
}
