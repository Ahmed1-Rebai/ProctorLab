import { CheckIcon, ClockIcon, CopyIcon, ListChecksIcon, RadarIcon, Trash2Icon } from 'lucide-react'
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
import { Section } from '@proctorlab/ui/components/Section'
import { cn } from '@proctorlab/ui/lib/utils'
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
  const closed = session.status === 'CLOSED'
  const results = (
    <Section id="session-results" title="Candidates and results">
      <ResultsTable sessionId={session.id} live={session.status === 'OPEN'} passingScore={exam?.result.passingScore ?? undefined}
        fileName={`results-${session.title.toLowerCase().replace(/[^a-z0-9]+/g, '-')}.csv`} />
    </Section>
  )
  return (
    <div className="space-y-8">
      <PageHeader
        above={[{ to: '/exams', label: 'Exams' }]}
        back={{ to: `/exams/${session.examId}`, label: session.examTitle }}
        crumb={session.title}
        title={<span className="inline-flex flex-wrap items-center gap-3">{session.title} <Badge variant={status.variant}>{status.label}</Badge></span>}
        meta={<>
          <span className="inline-flex items-center gap-1.5"><ClockIcon className="size-4" /> {formatDuration(session.durationMinutes)} per candidate</span>
          <span className="inline-flex items-center gap-1.5"><ListChecksIcon className="size-4" /> {plural(session.questionCount, 'question')}, {formatPoints(session.maxScore)}</span>
        </>}
        actions={<>
          <Button asChild variant={closed ? 'outline' : 'default'}>
            <Link to={`/sessions/${session.id}/monitor`}><RadarIcon /> {closed ? 'Flags and timeline' : 'Live dashboard'}</Link>
          </Button>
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

      <Lifecycle status={session.status} startsAt={session.startsAt} endsAt={session.endsAt} candidates={session.candidates.length} />

      <SessionPayment sessionId={session.id} />

      {/* Once it is over, the results are what people come for. */}
      {closed && results}

      {!closed && (
        <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,2fr)]">
          <section aria-labelledby="access-code-title" className="sheet flex flex-col gap-4 p-5">
            <div className="space-y-1">
              <h2 id="access-code-title" className="font-semibold">Access code</h2>
              <p className="text-sm text-muted-foreground">Read it out when candidates are ready to start.</p>
            </div>
            <div className="flex flex-1 items-center justify-between gap-3 rounded-lg bg-accent/60 px-4 py-3">
              <span className="font-mono text-3xl font-semibold tracking-[0.2em] select-all">{session.accessCode}</span>
              <Button variant="ghost" size="icon" aria-label="Copy the access code" onClick={copyCode}><CopyIcon /></Button>
            </div>
          </section>
          <section className="sheet p-5">
            <InviteCandidates sessionId={session.id} />
          </section>
        </div>
      )}

      <Workspaces sessionId={session.id} live={!closed} canPrewarm={!closed} />

      <CheckInReviews sessionId={session.id} live={session.status === 'OPEN'} />

      {!closed && results}
    </div>
  )
}

const STEPS = ['SCHEDULED', 'OPEN', 'CLOSED'] as const

/** Where the session is between being planned and being over: invite, sit, results. */
function Lifecycle({ status, startsAt, endsAt, candidates }: { status: (typeof STEPS)[number]; startsAt: string; endsAt: string; candidates: number }) {
  const current = STEPS.indexOf(status)
  const steps = [
    { title: 'Prepare', text: `${plural(candidates, 'candidate')} invited` },
    { title: status === 'SCHEDULED' ? 'Opens' : 'Opened', text: formatDateTime(startsAt) },
    { title: status === 'CLOSED' ? 'Closed' : 'Closes', text: formatDateTime(endsAt) },
  ]
  return (
    <ol aria-label="Where this session is" className="sheet grid overflow-hidden sm:grid-cols-3 sm:divide-x">
      {steps.map((step, index) => {
        const done = index < current
        const now = index === current
        return (
          <li key={step.title} aria-current={now ? 'step' : undefined}
            className={cn('flex items-center gap-3 px-5 py-3.5 max-sm:border-b max-sm:last:border-b-0', now && 'bg-accent/60')}>
            <span aria-hidden className={cn('grid size-6 shrink-0 place-items-center rounded-full text-xs font-semibold tabular-nums',
              done ? 'bg-success/15 text-success' : now ? 'bg-primary text-primary-foreground' : 'bg-muted text-muted-foreground')}>
              {done ? <CheckIcon className="size-3.5" /> : index + 1}
            </span>
            <span className="min-w-0">
              <span className={cn('block text-sm font-medium', !done && !now && 'text-muted-foreground')}>{step.title}</span>
              <span className="block truncate text-sm text-muted-foreground">{step.text}</span>
            </span>
          </li>
        )
      })}
    </ol>
  )
}
