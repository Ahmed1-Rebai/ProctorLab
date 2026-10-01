import { ArrowRightIcon, CheckCircle2Icon } from 'lucide-react'
import { Link } from 'react-router'
import { useMySessions, type MySession } from '@/api/queries'
import { formatDateTime, formatDuration, formatPoints, plural } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { OpenInSecureClient } from './OpenInSecureClient'
import { StartExamDialog } from './StartExamDialog'

function Action({ session }: { session: MySession }) {
  const score = session.gradingPending || session.score === null
    ? 'being graded…'
    : `${Number(session.score)} / ${formatPoints(session.maxScore)}`
  if (session.attemptStatus === 'TERMINATED') {
    return <Badge variant="outline">Ended by the proctor · {score}</Badge>
  }
  if (session.attemptStatus === 'SUBMITTED') {
    return (
      <div className="flex items-center gap-2 text-sm">
        <CheckCircle2Icon className="size-4 text-success" />
        Submitted · <span className="font-medium tabular-nums">{score}</span>
      </div>
    )
  }
  const secureClient = session.securityLevel === 'SECURE_CLIENT'
  if (secureClient && session.sessionStatus === 'OPEN') return <OpenInSecureClient session={session} />
  if (session.attemptStatus === 'IN_PROGRESS' && session.attemptId) {
    return <Button asChild><Link to={`/attempts/${session.attemptId}`}>Continue <ArrowRightIcon /></Link></Button>
  }
  if (session.sessionStatus === 'OPEN') return <StartExamDialog session={session} />
  if (session.sessionStatus === 'SCHEDULED') return <Badge variant="secondary">Opens {formatDateTime(session.startsAt)}</Badge>
  return <Badge variant="outline">Closed</Badge>
}

/** The exam sessions the signed-in person is invited to. */
export function MyExams() {
  const { data: sessions, error, isPending } = useMySessions()
  if (isPending) return <Skeleton className="h-24 w-full" />
  if (error) return <ProblemMessage error={error} />
  if (sessions.length === 0) {
    return (
      <p className="rounded-xl border border-dashed bg-card p-6 text-center text-sm text-muted-foreground">
        No exams yet. When your teacher invites you to a session, it will appear here.
      </p>
    )
  }
  return (
    <ul className="space-y-3">
      {sessions.map((session) => (
        <li key={session.sessionId} className="flex flex-wrap items-center justify-between gap-4 rounded-xl border bg-card p-4">
          <div className="space-y-1">
            <p className="font-medium">{session.title}</p>
            <p className="text-sm text-muted-foreground">
              {formatDateTime(session.startsAt)} → {formatDateTime(session.endsAt)} · {formatDuration(session.durationMinutes)} ·{' '}
              {plural(session.questionCount, 'question')}
              {session.securityLevel === 'SECURE_CLIENT' && ' · Secure Client'}
            </p>
          </div>
          <Action session={session} />
        </li>
      ))}
    </ul>
  )
}
