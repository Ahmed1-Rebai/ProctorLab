import { ArchiveRestoreIcon, FilePlus2Icon, GlobeIcon, MoreHorizontalIcon, PencilIcon, PlusIcon, ShieldCheckIcon, Trash2Icon } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { toast } from 'sonner'
import { useExams, useMe, useRestoreExam, type ExamSummary } from '@/api/queries'
import { PageHeader } from '@/components/PageHeader'
import { RemoveExamDialog } from '@/components/exam/RemoveExamDialog'
import { formatDateTime, formatDuration, formatPoints, SECURITY_LEVELS } from '@/components/format'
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
  const { data: exams, error, isPending } = useExams(archived)
  const [removing, setRemoving] = useState<ExamSummary>()

  return (
    <div className="space-y-8">
      <PageHeader
        title="Exams"
        description={`Everyone who creates exams at ${me?.organization?.name ?? me?.institution ?? 'your organization'} can see and edit these exams.`}
        actions={<Button asChild><Link to="/exams/new"><PlusIcon /> New exam</Link></Button>}
      />

      <div className="space-y-4">
        <div role="tablist" aria-label="Which exams" className="inline-flex rounded-lg border bg-card p-1 shadow-sheet">
          {[false, true].map((value) => (
            <button
              key={String(value)}
              type="button"
              role="tab"
              aria-selected={archived === value}
              onClick={() => setArchived(value)}
              className={cn(
                'rounded-md px-3.5 py-1.5 text-sm font-medium transition-colors',
                archived === value ? 'bg-primary text-primary-foreground shadow-sm' : 'text-muted-foreground hover:text-foreground',
              )}
            >
              {value ? 'Archived' : 'Active'}
            </button>
          ))}
        </div>

        {isPending ? (
          <Skeleton className="h-64 w-full rounded-xl" />
        ) : error ? (
          <ProblemMessage error={error} />
        ) : exams.length === 0 ? (
          archived ? (
            <p className="rounded-xl border border-dashed bg-card px-6 py-12 text-center text-muted-foreground">
              Archived exams appear here: an exam you remove after candidates took it is kept with their results.
            </p>
          ) : (
            <div className="flex flex-col items-center gap-4 rounded-xl border border-dashed bg-card px-6 py-16 text-center">
              <span className="grid size-12 place-items-center rounded-full bg-accent text-primary"><FilePlus2Icon className="size-6" /></span>
              <div className="space-y-1">
                <p className="font-medium">No exams yet</p>
                <p className="text-sm text-muted-foreground">Create your first exam, then add its questions and a coding task.</p>
              </div>
              <Button asChild><Link to="/exams/new"><PlusIcon /> Create an exam</Link></Button>
            </div>
          )
        ) : (
          <ExamTable exams={exams} archived={archived} onRemove={setRemoving} />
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
    <div className="overflow-hidden rounded-xl border bg-card shadow-sheet">
      <table className="w-full text-sm">
        <thead className="border-b bg-muted/40 text-left text-xs text-muted-foreground">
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
                  <span className={cn('inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-medium',
                    secure ? 'bg-primary/10 text-primary' : 'bg-muted text-muted-foreground')}>
                    <ModeIcon className="size-3.5" /> {SECURITY_LEVELS[exam.securityLevel].label}
                  </span>
                </td>
                <td className="hidden px-3 py-3.5 text-right tabular-nums md:table-cell">{exam.sessionCount}</td>
                <td className="hidden px-3 py-3.5 text-muted-foreground xl:table-cell">{formatDateTime(exam.updatedAt)}</td>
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
