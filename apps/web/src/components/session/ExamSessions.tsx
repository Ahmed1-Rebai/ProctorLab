import { Link } from 'react-router'
import { useExamSessions } from '@/api/queries'
import { formatDateTime, plural, SESSION_STATUS } from '@/components/format'
import { EmptyState } from '@proctorlab/ui/components/EmptyState'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Section } from '@proctorlab/ui/components/Section'
import { Badge } from '@proctorlab/ui/components/badge'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { ScheduleSessionDialog } from './ScheduleSessionDialog'

type Props = { examId: string; examTitle: string; durationMinutes: number; questionCount: number }

/** The sessions of one exam, shown on the exam page. */
export function ExamSessions({ examId, examTitle, durationMinutes, questionCount }: Props) {
  const { data: sessions, error, isPending } = useExamSessions(examId)

  return (
    <Section id="exam-sessions" title="Sessions"
      description={questionCount === 0 ? 'Add at least one question before scheduling a session.'
        : 'Each session has its own time window, access code and candidates.'}
      action={<ScheduleSessionDialog examId={examId} examTitle={examTitle} durationMinutes={durationMinutes} disabled={questionCount === 0} />}>
      {isPending ? <Skeleton className="h-20 w-full rounded-xl" /> : error ? <ProblemMessage error={error} /> : sessions.length === 0 ? (
        <EmptyState compact title="No sessions yet">Schedule one when the questions are ready.</EmptyState>
      ) : (
        <ul className="sheet divide-y overflow-hidden">
          {sessions.map((session) => (
            <li key={session.id}>
              <Link to={`/sessions/${session.id}`} className="flex flex-wrap items-center gap-x-6 gap-y-1.5 px-5 py-3.5 transition-colors hover:bg-accent/50">
                <span className="min-w-40 flex-1">
                  <span className="block font-medium">{session.title}</span>
                  <span className="block text-sm text-muted-foreground">{formatDateTime(session.startsAt)} to {formatDateTime(session.endsAt)}</span>
                </span>
                <span className="text-sm text-muted-foreground tabular-nums">{plural(session.candidateCount, 'candidate')}</span>
                {session.status !== 'CLOSED' && <span className="font-mono text-sm tracking-widest" title="Access code">{session.accessCode}</span>}
                <Badge variant={SESSION_STATUS[session.status].variant}>{SESSION_STATUS[session.status].label}</Badge>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Section>
  )
}
