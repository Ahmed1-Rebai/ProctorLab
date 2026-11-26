import { AwardIcon, DownloadIcon, RotateCcwIcon, UserMinusIcon } from 'lucide-react'
import { Link } from 'react-router'
import { useState } from 'react'
import { toast } from 'sonner'
import { downloadGradebookCsv, useCandidateMutations, useGradebook, useRejudge, useSessionCertificates, type GradebookRow } from '@/api/queries'
import { ConfirmDelete } from '@/components/exam/ConfirmDelete'
import { formatDateTime, formatPoints, plural } from '@/components/format'
import { EmptyState } from '@proctorlab/ui/components/EmptyState'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@proctorlab/ui/components/table'

const STATUS: Record<GradebookRow['status'], { label: string; variant: 'outline' | 'info' | 'warning' | 'success' | 'destructive' }> = {
  NOT_STARTED: { label: 'Not started', variant: 'outline' },
  CHECKING_IN: { label: 'Checking in', variant: 'warning' },
  IN_PROGRESS: { label: 'In progress', variant: 'info' },
  SUBMITTED: { label: 'Submitted', variant: 'success' },
  TERMINATED: { label: 'Ended by proctor', variant: 'destructive' },
}

/**
 * The gradebook: candidates, their status and score, and for a coding task the hidden tests they
 * passed. Refreshed every few seconds while the session is open or something is being graded.
 */
export function ResultsTable({ sessionId, live, fileName, passingScore }: {
  sessionId: string
  live: boolean
  fileName: string
  /** The exam's pass mark, in percent: each final score then says whether it passed. */
  passingScore?: number
}) {
  const { data: gradebook, error, isPending } = useGradebook(sessionId, live)
  const { data: certificates } = useSessionCertificates(sessionId)
  const rejudge = useRejudge(sessionId)
  const { remove } = useCandidateMutations(sessionId)
  const [downloading, setDownloading] = useState(false)

  async function download() {
    setDownloading(true)
    try {
      await downloadGradebookCsv(sessionId, fileName)
    } catch (e) {
      toast.error((e as Error).message)
    } finally {
      setDownloading(false)
    }
  }

  if (isPending) return <Skeleton className="h-32 w-full" />
  if (error) return <ProblemMessage error={error} />

  const rows = gradebook.rows
  const submitted = rows.filter((r) => r.status === 'SUBMITTED').length
  const certificateOf = (attemptId: string | null | undefined) => certificates?.find((c) => c.attemptId === attemptId)
  const passed = (row: GradebookRow) =>
    passingScore !== undefined && Number(row.maxScore) > 0 && (Number(row.score) / Number(row.maxScore)) * 100 + 1e-9 >= passingScore
  const passes = passingScore === undefined ? 0 : rows.filter((r) => r.status === 'SUBMITTED' && !(gradebook.coding && r.codingPoints === null) && passed(r)).length
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-muted-foreground">
          {plural(rows.length, 'candidate')}, {submitted} submitted
          {gradebook.average !== null && gradebook.average !== undefined && <>, average {Number(gradebook.average)} / {formatPoints(rows[0]?.maxScore ?? 0)}</>}
          {gradebook.pending > 0 && `, ${gradebook.pending} being graded`}
          {passingScore !== undefined && `, ${passes} passed (pass mark ${passingScore}%)`}
        </p>
        <div className="flex gap-2">
          {gradebook.coding && (
            <ConfirmDelete title="Grade everyone again?" confirmLabel="Grade again" cancelLabel="Cancel"
              description="Every candidate is graded again with the hidden tests and the solution the exam has now. Fix a hidden test first, then check it against your solution; the new grades replace the old ones."
              onConfirm={() => rejudge.mutate(undefined, {
                onSuccess: (result) => toast.success(result.queued === 0 ? 'Nobody to grade yet' : `Grading ${plural(result.queued, 'candidate')} again`),
                onError: (e) => toast.error(e.message),
              })}>
              <Button variant="outline" size="sm" disabled={rejudge.isPending}><RotateCcwIcon /> Grade again</Button>
            </ConfirmDelete>
          )}
          <Button variant="outline" size="sm" onClick={download} disabled={downloading || rows.length === 0}>
            <DownloadIcon /> Download CSV
          </Button>
        </div>
      </div>
      {rows.length === 0 ? (
        <EmptyState compact title="No candidates yet">Invite them by email, or import a CSV file.</EmptyState>
      ) : (
        <div className="sheet overflow-hidden">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Candidate</TableHead>
                <TableHead>Status</TableHead>
                <TableHead>Submitted</TableHead>
                {gradebook.coding && <TableHead className="text-right">Hidden tests</TableHead>}
                <TableHead className="text-right">Score</TableHead>
                <TableHead><span className="sr-only">Actions</span></TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {rows.map((row) => (
                <TableRow key={row.email}>
                  <TableCell>
                    <div className="font-medium">{row.name ?? row.email}</div>
                    {row.name && <div className="text-xs text-muted-foreground">{row.email}</div>}
                  </TableCell>
                  <TableCell><Badge variant={STATUS[row.status].variant}>{STATUS[row.status].label}</Badge></TableCell>
                  <TableCell className="text-muted-foreground">
                    {row.submittedAt ? formatDateTime(row.submittedAt) : '—'}
                    {row.autoSubmitted && <span className="ml-1 text-xs">(time ran out)</span>}
                  </TableCell>
                  {gradebook.coding && (
                    <TableCell className="text-right tabular-nums" data-grading={row.grading ?? ''}>
                      {row.testsTotal === null || row.testsTotal === undefined
                        ? (row.grading === 'ERROR' ? <span className="text-destructive">Could not grade</span> : row.status === 'SUBMITTED' || row.status === 'TERMINATED' ? 'Grading…' : '—')
                        : `${row.testsPassed} / ${row.testsTotal}`}
                    </TableCell>
                  )}
                  <TableCell className="text-right tabular-nums">
                    {row.status !== 'SUBMITTED' && row.status !== 'TERMINATED' ? '—'
                      : gradebook.coding && row.codingPoints === null ? 'Grading…' : (
                        <span className="inline-flex items-center justify-end gap-2">
                          {passingScore !== undefined && row.status === 'SUBMITTED' && (
                            <span className={passed(row) ? 'text-xs font-medium text-success' : 'text-xs text-muted-foreground'}>
                              {passed(row) ? 'passed' : 'below the pass mark'}
                            </span>
                          )}
                          {`${Number(row.score)} / ${formatPoints(row.maxScore)}`}
                          {certificateOf(row.attemptId) && (
                            <a href={certificateOf(row.attemptId)!.pdfUrl} target="_blank" rel="noreferrer" className="text-primary"
                              title={`Certificate ${certificateOf(row.attemptId)!.code}`} aria-label={`Certificate of ${row.name ?? row.email}`}>
                              <AwardIcon className="size-4" />
                            </a>
                          )}
                        </span>
                      )}
                  </TableCell>
                  <TableCell className="text-right">
                    {gradebook.coding && row.attemptId && (row.status === 'SUBMITTED' || row.status === 'TERMINATED') && (
                      <Button asChild variant="ghost" size="sm"><Link to={`/sessions/${sessionId}/attempts/${row.attemptId}`}>Review</Link></Button>
                    )}
                    {row.status === 'NOT_STARTED' && (
                      <Button variant="ghost" size="icon" aria-label={`Remove ${row.email}`} disabled={remove.isPending}
                        onClick={() => remove.mutate(row.email, {
                          onSuccess: () => toast.success(`${row.email} removed`),
                          onError: (e) => toast.error(e.message),
                        })}>
                        <UserMinusIcon />
                      </Button>
                    )}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}
    </div>
  )
}
