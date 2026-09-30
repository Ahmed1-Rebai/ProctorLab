import { Link } from 'react-router'
import { useExamSessions } from '@/api/queries'
import { formatDateTime, plural, SESSION_STATUS } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { ScheduleSessionDialog } from './ScheduleSessionDialog'

type Props = { examId: string; examTitle: string; durationMinutes: number; questionCount: number }

/** The sessions of one exam, shown on the exam page. */
export function ExamSessions({ examId, examTitle, durationMinutes, questionCount }: Props) {
  const { data: sessions, error, isPending } = useExamSessions(examId)

  return (
    <section className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold">Sessions</h2>
          <p className="text-sm text-muted-foreground">
            {questionCount === 0 ? 'Add at least one question before scheduling a session.'
              : 'Each session has its own time window, access code and candidates.'}
          </p>
        </div>
        <ScheduleSessionDialog examId={examId} examTitle={examTitle} durationMinutes={durationMinutes}
          disabled={questionCount === 0} />
      </div>
      {isPending ? <Skeleton className="h-20 w-full" /> : error ? <ProblemMessage error={error} /> : sessions.length === 0 ? (
        <p className="rounded-xl border border-dashed bg-card p-6 text-center text-sm text-muted-foreground">No sessions yet.</p>
      ) : (
        <ul className="divide-y overflow-hidden rounded-xl border bg-card">
          {sessions.map((session) => (
            <li key={session.id}>
              <Link to={`/sessions/${session.id}`} className="flex flex-wrap items-center gap-x-6 gap-y-1 px-4 py-3 hover:bg-accent">
                <span className="min-w-40 flex-1 font-medium">{session.title}</span>
                <span className="text-sm text-muted-foreground">
                  {formatDateTime(session.startsAt)} → {formatDateTime(session.endsAt)}
                </span>
                <span className="text-sm text-muted-foreground tabular-nums">{plural(session.candidateCount, 'candidate')}</span>
                <span className="font-mono text-sm tracking-widest">{session.accessCode}</span>
                <Badge variant={SESSION_STATUS[session.status].variant}>{SESSION_STATUS[session.status].label}</Badge>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
