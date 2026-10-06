import { ArrowRightIcon, BoxIcon, BoxesIcon, FileTextIcon, PlusIcon } from 'lucide-react'
import { Link } from 'react-router'
import { useEnvironments, useExams, useMe } from '@/api/queries'
import { isStaff } from '@/app/roles'
import { PageHeader } from '@/components/PageHeader'
import { MyCertificates } from '@/components/attempt/MyCertificates'
import { MyExams } from '@/components/attempt/MyExams'
import { BuildStatus } from '@/components/environment/BuildStatus'
import { formatDateTime, formatDuration, plural } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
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
        <PageHeader title={`${greeting()}, ${firstName}`}
          description="The exams you are invited to. Open one when its session starts; your answers save as you go." />
        <MyCertificates />
        <MyExams />
      </div>
    )
  }

  return (
    <div className="space-y-10">
      <PageHeader
        title={`${greeting()}, ${firstName}`}
        description={`What is happening at ${me.organization?.name ?? me.institution}.`}
        actions={<>
          <Button asChild variant="outline"><Link to="/environments"><BoxesIcon /> Environments</Link></Button>
          <Button asChild><Link to="/exams/new"><PlusIcon /> New exam</Link></Button>
        </>}
      />
      <div className="grid gap-8 lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <RecentExams />
        <EnvironmentList />
      </div>
      <section className="space-y-4">
        <h2 className="text-lg font-semibold tracking-tight">Exams you are invited to</h2>
        <MyExams />
      </section>
    </div>
  )
}

function SectionTitle({ title, to, label }: { title: string; to: string; label: string }) {
  return (
    <div className="flex items-baseline justify-between gap-4">
      <h2 className="text-lg font-semibold tracking-tight">{title}</h2>
      <Link to={to} className="inline-flex items-center gap-1 text-sm font-medium text-primary hover:underline">
        {label} <ArrowRightIcon className="size-3.5" />
      </Link>
    </div>
  )
}

/** The exams changed last: where a teacher usually picks up. */
function RecentExams() {
  const { data: exams, error, isPending } = useExams()
  return (
    <section className="space-y-4">
      <SectionTitle title="Recent exams" to="/exams" label="All exams" />
      {isPending ? <Skeleton className="h-56 w-full rounded-xl" /> : error ? <ProblemMessage error={error} /> : exams.length === 0 ? (
        <div className="rounded-xl border border-dashed bg-card px-6 py-10 text-center">
          <p className="font-medium">No exams yet</p>
          <p className="mt-1 text-sm text-muted-foreground">Write the questions, then schedule a session and invite candidates.</p>
          <Button asChild className="mt-4"><Link to="/exams/new"><PlusIcon /> Create an exam</Link></Button>
        </div>
      ) : (
        <ul className="divide-y overflow-hidden rounded-xl border bg-card shadow-sheet">
          {exams.slice(0, 5).map((exam) => (
            <li key={exam.id}>
              <Link to={`/exams/${exam.id}`} className="flex items-center gap-4 px-4 py-3.5 transition-colors hover:bg-accent/50">
                <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-accent text-primary"><FileTextIcon className="size-4" /></span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate font-medium">{exam.title}</span>
                  <span className="block text-xs text-muted-foreground">
                    {plural(exam.itemCount, 'question')}, {formatDuration(exam.durationMinutes)}, {plural(exam.sessionCount, 'session')}
                  </span>
                </span>
                <span className="hidden text-xs text-muted-foreground sm:block">{formatDateTime(exam.updatedAt)}</span>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

/** The environments and whether their latest build can be used. */
function EnvironmentList() {
  const { data: environments, error, isPending } = useEnvironments()
  return (
    <section className="space-y-4">
      <SectionTitle title="Environments" to="/environments" label="Manage" />
      {isPending ? <Skeleton className="h-56 w-full rounded-xl" /> : error ? <ProblemMessage error={error} /> : environments.length === 0 ? (
        <div className="rounded-xl border border-dashed bg-card px-6 py-10 text-center text-sm text-muted-foreground">
          A coding task needs an environment: a template with the tools and libraries candidates use, and no internet.
        </div>
      ) : (
        <ul className="divide-y overflow-hidden rounded-xl border bg-card shadow-sheet">
          {environments.slice(0, 5).map((environment) => (
            <li key={environment.id}>
              <Link to={`/environments/${environment.id}`} className="flex items-center gap-3 px-4 py-3.5 transition-colors hover:bg-accent/50">
                <BoxIcon className="size-4 shrink-0 text-muted-foreground" />
                <span className="min-w-0 flex-1 truncate text-sm font-medium">{environment.name}</span>
                <BuildStatus build={environment.latestBuild} />
              </Link>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
