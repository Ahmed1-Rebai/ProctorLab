import { ArchiveRestoreIcon, FilePlus2Icon, GlobeIcon, MoreHorizontalIcon, PencilIcon, PlusIcon, SearchIcon, ShieldCheckIcon, Trash2Icon } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { toast } from 'sonner'
import { useExams, useMe, useRestoreExam, type ExamSummary } from '@/api/queries'
import { PageHeader } from '@/components/PageHeader'
import { RemoveExamDialog } from '@/components/exam/RemoveExamDialog'
import { formatDuration, formatPoints, SECURITY_LEVELS, timeAgo } from '@/components/format'
import { EmptyState } from '@proctorlab/ui/components/EmptyState'
import { Segmented } from '@proctorlab/ui/components/Segmented'
import { Input } from '@proctorlab/ui/components/input'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@proctorlab/ui/components/dropdown-menu'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { cn } from '@proctorlab/ui/lib/utils'

export function ExamsPage() {
  const { data: me } = useMe()
  const [archived, setArchived] = useState(false)
  const [search, setSearch] = useState('')
  const { data: exams, error, isPending } = useExams(archived)
  const [removing, setRemoving] = useState<ExamSummary>()
  const words = search.trim().toLowerCase()
  const found = exams?.filter((exam) => exam.title.toLowerCase().includes(words))

  return (
    <div className="space-y-8">
      <PageHeader
        title="Exams"
        description={`Everyone who creates exams at ${me?.organization?.name ?? me?.institution ?? 'your organization'} can see and edit these.`}
        actions={<Button asChild><Link to="/exams/new"><PlusIcon /> New exam</Link></Button>}
      />

      <div className="space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <Segmented label="Which exams" value={archived ? 'archived' : 'active'} onChange={(value) => setArchived(value === 'archived')}
            options={[{ value: 'active', label: 'Active' }, { value: 'archived', label: 'Archived' }]} />
          <div className="relative w-full sm:w-72">
            <SearchIcon className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
            <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Find an exam by its title"
              aria-label="Find an exam by its title" className="pl-9" />
          </div>
        </div>

        {isPending ? (
          <Skeleton className="h-64 w-full rounded-xl" />
        ) : error ? (
          <ProblemMessage error={error} />
        ) : exams.length === 0 ? (
          archived ? (
            <EmptyState compact title="No archived exams">
              An exam you remove after candidates took it is kept here, with their results.
            </EmptyState>
          ) : (
            <EmptyState icon={FilePlus2Icon} title="No exams yet"
              action={<Button asChild><Link to="/exams/new"><PlusIcon /> Create an exam</Link></Button>}>
              Create your first exam, then add its questions and a coding task.
            </EmptyState>
          )
        ) : found!.length === 0 ? (
          <EmptyState compact title={`No exam has “${search.trim()}” in its title`}
            action={<Button variant="outline" size="sm" onClick={() => setSearch('')}>Show every exam</Button>} />
        ) : (
          <ExamTable exams={found!} archived={archived} onRemove={setRemoving} />
        )}
      </div>

      {removing && (
        <RemoveExamDialog exam={removing} open onOpenChange={(open) => { if (!open) setRemoving(undefined) }}
          onRemoved={() => setRemoving(undefined)} />
      )}
    </div>
  )
}

function ExamTable({ exams, archived, onRemove }: { exams: ExamSummary[]; archived: boolean; onRemove: (exam: ExamSummary) => void }) {
  const navigate = useNavigate()
  const restore = useRestoreExam()
  return (
    <div className="sheet overflow-hidden">
      <table className="w-full text-sm">
        <thead className="border-b bg-muted/40 text-left text-[0.8125rem] text-muted-foreground">
          <tr>
            <th scope="col" className="px-5 py-3 font-medium">Exam</th>
            <th scope="col" className="hidden px-3 py-3 text-right font-medium sm:table-cell">Questions</th>
            <th scope="col" className="hidden px-3 py-3 text-right font-medium sm:table-cell">Points</th>
            <th scope="col" className="hidden px-3 py-3 font-medium md:table-cell">Duration</th>
            <th scope="col" className="hidden px-3 py-3 font-medium lg:table-cell">Mode</th>
            <th scope="col" className="hidden px-3 py-3 text-right font-medium md:table-cell">Sessions</th>
            <th scope="col" className="hidden px-3 py-3 font-medium xl:table-cell">Last change</th>
            <th scope="col" className="w-14 px-3 py-3"><span className="sr-only">Actions</span></th>
          </tr>
        </thead>
        <tbody className="divide-y">
          {exams.map((exam) => {
            const secure = exam.securityLevel === 'SECURE_CLIENT'
            const ModeIcon = secure ? ShieldCheckIcon : GlobeIcon
            return (
              <tr key={exam.id} data-exam={exam.id} className="group cursor-pointer transition-colors hover:bg-accent/50"
                onClick={() => navigate(`/exams/${exam.id}`)}>
                <td className="px-5 py-3.5">
                  <Link to={`/exams/${exam.id}`} onClick={(e) => e.stopPropagation()}
                    className="font-medium text-foreground underline-offset-4 group-hover:underline">
                    {exam.title}
                  </Link>
                  <p className="mt-0.5 text-xs text-muted-foreground sm:hidden">
                    {exam.itemCount} {exam.itemCount === 1 ? 'question' : 'questions'}, {formatDuration(exam.durationMinutes)}
                  </p>
                </td>
                <td className="hidden px-3 py-3.5 text-right tabular-nums sm:table-cell">{exam.itemCount}</td>
                <td className="hidden px-3 py-3.5 text-right tabular-nums sm:table-cell">{formatPoints(exam.totalPoints)}</td>
                <td className="hidden px-3 py-3.5 md:table-cell">{formatDuration(exam.durationMinutes)}</td>
                <td className="hidden px-3 py-3.5 lg:table-cell">
                  <span className="inline-flex items-center gap-1.5 text-muted-foreground">
                    <ModeIcon className={cn('size-4', secure && 'text-primary')} aria-hidden /> {SECURITY_LEVELS[exam.securityLevel].label}
                  </span>
                </td>
                <td className="hidden px-3 py-3.5 text-right tabular-nums md:table-cell">{exam.sessionCount}</td>
                <td className="hidden px-3 py-3.5 text-muted-foreground xl:table-cell">{timeAgo(exam.updatedAt)}</td>
                <td className="px-3 py-3.5 text-right" onClick={(e) => e.stopPropagation()}>
                  <DropdownMenu>
                    <DropdownMenuTrigger asChild>
                      <Button variant="ghost" size="icon-sm" aria-label={`Actions for ${exam.title}`}
                        className="text-muted-foreground opacity-70 group-hover:opacity-100 data-[state=open]:opacity-100">
                        <MoreHorizontalIcon />
                      </Button>
                    </DropdownMenuTrigger>
                    <DropdownMenuContent align="end" className="w-44">
                      <DropdownMenuItem onSelect={() => navigate(`/exams/${exam.id}`)}><PencilIcon /> Open</DropdownMenuItem>
                      <DropdownMenuSeparator />
                      {archived ? (
                        <DropdownMenuItem onSelect={() => restore.mutate(exam.id, {
                          onSuccess: () => toast.success('Exam restored'),
                          onError: (e) => toast.error(e.message),
                        })}>
                          <ArchiveRestoreIcon /> Restore
                        </DropdownMenuItem>
                      ) : (
                        <DropdownMenuItem variant="destructive" onSelect={() => onRemove(exam)}>
                          <Trash2Icon /> Remove…
                        </DropdownMenuItem>
                      )}
                    </DropdownMenuContent>
                  </DropdownMenu>
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
