import { ArrowRightIcon, BoxIcon, CalendarClockIcon, FileTextIcon, PlusIcon, RadarIcon, UsersIcon } from 'lucide-react'
import { Link } from 'react-router'
import { useCurrentSessions, useEnvironments, useExams, useMe, useMySessions } from '@/api/queries'
import { isStaff } from '@/app/roles'
import { PageHeader } from '@/components/PageHeader'
import { MyCertificates } from '@/components/attempt/MyCertificates'
import { MyExams } from '@/components/attempt/MyExams'
import { BuildStatus } from '@/components/environment/BuildStatus'
import { formatDateTime, formatDuration, plural, timeAgo, timeUntil } from '@/components/format'
import { EmptyState } from '@proctorlab/ui/components/EmptyState'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Section } from '@proctorlab/ui/components/Section'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Skeleton } from '@proctorlab/ui/components/skeleton'

function greeting() {
  const hour = new Date().getHours()
  return hour < 12 ? 'Good morning' : hour < 18 ? 'Good afternoon' : 'Good evening'
}

export function HomePage() {
  const { data: me, error, isPending } = useMe()
  if (isPending) return <Skeleton className="h-40 w-full rounded-xl" />
  if (error) return <ProblemMessage error={error} />
  const firstName = (me.name ?? me.username).split(' ')[0]

  if (!isStaff(me)) {
    return (
      <div className="space-y-8">
        <PageHeader title={`${greeting()}, ${firstName}`} crumb="My exams"
          description="Open an exam when its session starts. Your answers are saved as you go." />
        <MyExams />
        <MyCertificates />
      </div>
    )
  }

  return (
    <div className="space-y-10">
      <PageHeader
        title={`${greeting()}, ${firstName}`}
        crumb="Overview"
        description={`Sessions, exams and environments at ${me.organization?.name ?? me.institution}.`}
        actions={<Button asChild><Link to="/exams/new"><PlusIcon /> New exam</Link></Button>}
      />
      <CurrentSessions />
      <div className="grid gap-x-8 gap-y-10 lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <RecentExams />
        <EnvironmentList />
      </div>
      <InvitedExams />
    </div>
  )
}

const more = (to: string, label: string) => (
  <Link to={to} className="inline-flex items-center gap-1 rounded-sm text-sm font-medium text-primary hover:underline">
    {label} <ArrowRightIcon className="size-3.5" aria-hidden />
  </Link>
)

/** What is happening: the sessions open now (with their live dashboard), then the ones coming. */
function CurrentSessions() {
  const { sessions, error, isPending } = useCurrentSessions()
  return (
    <Section id="home-sessions" title="Sessions" description="Open now and coming up, across your exams.">
      {isPending ? <Skeleton className="h-24 w-full rounded-xl" /> : error ? <ProblemMessage error={error} /> : sessions.length === 0 ? (
        <EmptyState compact title="No session is open or scheduled">
          Open an exam and schedule a session: it gets its own time window, access code and candidates.
        </EmptyState>
      ) : (
        <ul className="sheet divide-y overflow-hidden">
          {sessions.map((session) => {
            const open = session.status === 'OPEN'
            return (
              <li key={session.id} className="relative flex flex-wrap items-center gap-x-6 gap-y-3 py-4 pr-5 pl-6">
                {open && <span aria-hidden className="absolute inset-y-0 left-0 w-1 bg-success" />}
                <div className="min-w-0 flex-1 space-y-1">
                  <div className="flex flex-wrap items-center gap-2.5">
                    <Link to={`/sessions/${session.id}`} className="truncate font-medium underline-offset-4 hover:underline">{session.title}</Link>
                    {open
                      ? <Badge variant="success">Open now</Badge>
                      : <Badge variant="info"><CalendarClockIcon /> Opens {timeUntil(session.startsAt)}</Badge>}
                  </div>
                  <p className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-muted-foreground">
                    <span className="truncate">{session.examTitle}</span>
                    <span className="inline-flex items-center gap-1.5"><UsersIcon className="size-3.5" /> {plural(session.candidateCount, 'candidate')}</span>
                    <span>{open ? `until ${formatDateTime(session.endsAt)}` : formatDateTime(session.startsAt)}</span>
                  </p>
                </div>
                {open
                  ? <Button asChild><Link to={`/sessions/${session.id}/monitor`}><RadarIcon /> Live dashboard</Link></Button>
                  : <Button asChild variant="outline"><Link to={`/sessions/${session.id}`}>Prepare</Link></Button>}
              </li>
            )
          })}
        </ul>
      )}
    </Section>
  )
}

/** The exams changed last: where a teacher usually picks up. */
function RecentExams() {
  const { data: exams, error, isPending } = useExams()
  return (
    <Section id="home-exams" title="Recent exams" action={more('/exams', 'All exams')}>
      {isPending ? <Skeleton className="h-56 w-full rounded-xl" /> : error ? <ProblemMessage error={error} /> : exams.length === 0 ? (
        <EmptyState icon={FileTextIcon} title="No exams yet"
          action={<Button asChild><Link to="/exams/new"><PlusIcon /> Create an exam</Link></Button>}>
          Write the questions, then schedule a session and invite candidates.
        </EmptyState>
      ) : (
        <ul className="sheet divide-y overflow-hidden">
          {exams.slice(0, 5).map((exam) => (
            <li key={exam.id}>
              <Link to={`/exams/${exam.id}`} className="flex items-center gap-4 px-5 py-3.5 transition-colors hover:bg-accent/50">
                <span className="min-w-0 flex-1">
                  <span className="block truncate font-medium">{exam.title}</span>
                  <span className="block text-sm text-muted-foreground">
                    {plural(exam.itemCount, 'question')}, {formatDuration(exam.durationMinutes)}, {plural(exam.sessionCount, 'session')}
                  </span>
                </span>
                <span className="hidden shrink-0 text-sm text-muted-foreground sm:block">changed {timeAgo(exam.updatedAt)}</span>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Section>
  )
}

/** The environments and whether their latest build can be used. */
function EnvironmentList() {
  const { data: environments, error, isPending } = useEnvironments()
  return (
    <Section id="home-environments" title="Environments" action={more('/environments', 'Manage')}>
      {isPending ? <Skeleton className="h-56 w-full rounded-xl" /> : error ? <ProblemMessage error={error} /> : environments.length === 0 ? (
        <EmptyState compact title="No environment yet">
          A coding task needs one: a template with the tools and libraries candidates use, and no internet.
        </EmptyState>
      ) : (
        <ul className="sheet divide-y overflow-hidden">
          {environments.slice(0, 5).map((environment) => (
            <li key={environment.id}>
              <Link to={`/environments/${environment.id}`} className="flex items-center gap-3 px-5 py-3.5 transition-colors hover:bg-accent/50">
                <BoxIcon className="size-4 shrink-0 text-muted-foreground" aria-hidden />
                <span className="min-w-0 flex-1 truncate font-medium">{environment.name}</span>
                <BuildStatus build={environment.latestBuild} />
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Section>
  )
}

/** A teacher can also be a candidate (a colleague's session): shown only when they are invited somewhere. */
function InvitedExams() {
  const { data: sessions } = useMySessions()
  if (!sessions?.length) return null
  return (
    <div className="space-y-4 border-t pt-8">
      <div className="space-y-1">
        <p className="type-heading">Exams you are invited to</p>
        <p className="text-sm text-muted-foreground">Sessions where you are a candidate.</p>
      </div>
      <MyExams />
    </div>
  )
}
