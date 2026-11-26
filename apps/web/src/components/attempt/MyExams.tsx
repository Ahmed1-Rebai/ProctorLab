import { ArrowRightIcon, AwardIcon, CalendarClockIcon, ClockIcon, ListChecksIcon, ShieldCheckIcon } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { useMyCertificates, useMySessions, type MyCertificate, type MySession } from '@/api/queries'
import { formatDateTime, formatDuration, formatPoints, plural, timeUntil } from '@/components/format'
import { EmptyState } from '@proctorlab/ui/components/EmptyState'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { OpenInSecureClient } from './OpenInSecureClient'
import { StartExamDialog } from './StartExamDialog'

const finished = (session: MySession) => session.attemptStatus === 'SUBMITTED' || session.attemptStatus === 'TERMINATED'
/** Open now, and not handed in: what the candidate came for. */
const sittable = (session: MySession) => session.sessionStatus === 'OPEN' && !finished(session)
const upcoming = (session: MySession) => session.sessionStatus === 'SCHEDULED' && !finished(session)

/** How many past exams are listed before "Show all". */
const PAST_SHOWN = 5

/**
 * The exam sessions the signed-in person is invited to, in the order they matter: what can be taken now, what is
 * coming, then what is over (newest first, with the score).
 */
export function MyExams({ emptyHint = 'When you are invited to a session, it appears here.' }: { emptyHint?: string }) {
  const { data: sessions, error, isPending } = useMySessions()
  const { data: certificates } = useMyCertificates(sessions?.some((s) => s.gradingPending))
  const [allPast, setAllPast] = useState(false)
  const now = useMinute()

  if (isPending) return <Skeleton className="h-28 w-full rounded-xl" />
  if (error) return <ProblemMessage error={error} />
  if (sessions.length === 0) return <EmptyState compact title="No exams yet">{emptyHint}</EmptyState>

  const open = sessions.filter(sittable)
  const next = sessions.filter(upcoming).sort((a, b) => Date.parse(a.startsAt) - Date.parse(b.startsAt))
  const past = sessions.filter((s) => !sittable(s) && !upcoming(s)).sort((a, b) => Date.parse(b.startsAt) - Date.parse(a.startsAt))
  const certificateOf = (session: MySession) => certificates?.find((c) => c.attemptId === session.attemptId)

  return (
    <div className="space-y-8">
      {open.length > 0 && (
        <section aria-labelledby="exams-open" className="space-y-3">
          <h2 id="exams-open" className="type-heading">Open now</h2>
          <ul className="space-y-3">
            {open.map((session) => <OpenExam key={session.sessionId} session={session} />)}
          </ul>
        </section>
      )}

      {next.length > 0 && (
        <section aria-labelledby="exams-next" className="space-y-3">
          <h2 id="exams-next" className="type-heading">Coming up</h2>
          <ul className="sheet divide-y overflow-hidden">
            {next.map((session) => (
              <li key={session.sessionId} className="flex flex-wrap items-center gap-x-6 gap-y-2 px-5 py-4">
                <div className="min-w-0 flex-1 space-y-1">
                  <p className="truncate font-medium">{session.title}</p>
                  <Facts session={session} />
                </div>
                <Badge variant="info"><CalendarClockIcon /> Opens {timeUntil(session.startsAt, now)}</Badge>
              </li>
            ))}
          </ul>
        </section>
      )}

      {open.length === 0 && next.length === 0 && (
        <EmptyState compact title="Nothing to sit right now">{emptyHint}</EmptyState>
      )}

      {past.length > 0 && (
        <section aria-labelledby="exams-past" className="space-y-3">
          <h2 id="exams-past" className="type-heading">Past exams</h2>
          <ul className="sheet divide-y overflow-hidden">
            {(allPast ? past : past.slice(0, PAST_SHOWN)).map((session) => (
              <li key={session.sessionId} className="flex flex-wrap items-center gap-x-6 gap-y-2 px-5 py-3.5">
                <div className="min-w-0 flex-1">
                  <p className="truncate font-medium">{session.title}</p>
                  <p className="text-sm text-muted-foreground">{formatDateTime(session.startsAt)}</p>
                </div>
                <Outcome session={session} certificate={certificateOf(session)} />
              </li>
            ))}
          </ul>
          {past.length > PAST_SHOWN && (
            <Button variant="ghost" size="sm" className="-ml-2" aria-expanded={allPast} onClick={() => setAllPast(!allPast)}>
              {allPast ? 'Show fewer' : `Show all ${past.length} past exams`}
            </Button>
          )}
        </section>
      )}
    </div>
  )
}

/** The facts a candidate needs before sitting: how long, how many questions, and whether it needs the Secure Client. */
function Facts({ session }: { session: MySession }) {
  return (
    <p className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-muted-foreground">
      <span className="inline-flex items-center gap-1.5"><ClockIcon className="size-3.5" /> {formatDuration(session.durationMinutes)}</span>
      <span className="inline-flex items-center gap-1.5"><ListChecksIcon className="size-3.5" /> {plural(session.questionCount, 'question')}</span>
      {session.securityLevel === 'SECURE_CLIENT' && (
        <span className="inline-flex items-center gap-1.5"><ShieldCheckIcon className="size-3.5" /> Secure Client</span>
      )}
      <span>{session.sessionStatus === 'SCHEDULED' ? `opens ${formatDateTime(session.startsAt)}` : `until ${formatDateTime(session.endsAt)}`}</span>
    </p>
  )
}

/** An exam that can be taken now: the one thing on the page with a main button. */
function OpenExam({ session }: { session: MySession }) {
  const started = session.attemptStatus === 'IN_PROGRESS' || session.attemptStatus === 'CHECKING_IN'
  return (
    <li className="sheet relative flex flex-wrap items-center gap-x-6 gap-y-4 overflow-hidden py-5 pr-5 pl-6">
      {/* The open exam's edge is signal blue: the same mark as the page you are on in the sidebar. */}
      <span aria-hidden className="absolute inset-y-0 left-0 w-1 bg-primary" />
      <div className="min-w-0 flex-1 space-y-1.5">
        <div className="flex flex-wrap items-center gap-2.5">
          <p className="text-lg font-semibold tracking-tight">{session.title}</p>
          {started && <Badge variant="warning">Started: your time is running</Badge>}
        </div>
        <Facts session={session} />
      </div>
      {session.securityLevel === 'SECURE_CLIENT' ? <OpenInSecureClient session={session} />
        : session.attemptStatus === 'IN_PROGRESS' && session.attemptId
          ? <Button asChild size="lg"><Link to={`/attempts/${session.attemptId}`}>Continue <ArrowRightIcon /></Link></Button>
          : <StartExamDialog session={session} />}
    </li>
  )
}

/** How a past exam ended: the score, with the certificate when there is one; or that it was not taken. */
function Outcome({ session, certificate }: { session: MySession; certificate: MyCertificate | undefined }) {
  if (!finished(session)) {
    return <span className="text-sm text-muted-foreground">{session.attemptId ? 'Not handed in' : 'Not taken'}</span>
  }
  const pending = session.gradingPending || session.score === null
  return (
    <div className="flex flex-wrap items-center justify-end gap-3 text-sm">
      {session.attemptStatus === 'TERMINATED' && <Badge variant="destructive">Ended by the proctor</Badge>}
      {pending ? (
        <span className="text-muted-foreground">Being graded…</span>
      ) : (
        <span className="tabular-nums">
          <span className="font-semibold">{Number(session.score)}</span>
          <span className="text-muted-foreground"> / {formatPoints(session.maxScore)}</span>
        </span>
      )}
      {certificate && (
        <Button asChild size="sm" variant="outline"><a href={certificate.pdfUrl}><AwardIcon /> Certificate</a></Button>
      )}
    </div>
  )
}

/** The time, every minute, for "opens in 20 min". */
function useMinute() {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 60_000)
    return () => clearInterval(timer)
  }, [])
  return now
}
