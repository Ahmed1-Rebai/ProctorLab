import { DownloadIcon, UserMinusIcon } from 'lucide-react'
import { useState } from 'react'
import { toast } from 'sonner'
import { downloadResultsCsv, useCandidateMutations, useResults, type ResultRow } from '@/api/queries'
import { formatDateTime, formatPoints, plural } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@proctorlab/ui/components/table'

const STATUS: Record<ResultRow['status'], { label: string; variant: 'default' | 'secondary' | 'outline' }> = {
  NOT_STARTED: { label: 'Not started', variant: 'outline' },
  CHECKING_IN: { label: 'Checking in', variant: 'outline' },
  IN_PROGRESS: { label: 'In progress', variant: 'secondary' },
  SUBMITTED: { label: 'Submitted', variant: 'default' },
  TERMINATED: { label: 'Ended by proctor', variant: 'outline' },
}

/** Candidates and their results; refreshed every 10 s while the session is open. */
export function ResultsTable({ sessionId, live, fileName }: { sessionId: string; live: boolean; fileName: string }) {
  const { data: rows, error, isPending } = useResults(sessionId, live)
  const { remove } = useCandidateMutations(sessionId)
  const [downloading, setDownloading] = useState(false)

  async function download() {
    setDownloading(true)
    try {
      await downloadResultsCsv(sessionId, fileName)
    } catch (e) {
      toast.error((e as Error).message)
    } finally {
      setDownloading(false)
    }
  }

  if (isPending) return <Skeleton className="h-32 w-full" />
  if (error) return <ProblemMessage error={error} />

  const submitted = rows.filter((r) => r.status === 'SUBMITTED').length
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-muted-foreground">
          {plural(rows.length, 'candidate')} · {submitted} submitted{live && ' · updates every 10 seconds'}
        </p>
        <Button variant="outline" size="sm" onClick={download} disabled={downloading || rows.length === 0}>
          <DownloadIcon /> Download CSV
        </Button>
      </div>
      {rows.length === 0 ? (
        <p className="rounded-xl border border-dashed bg-card p-6 text-center text-sm text-muted-foreground">
          No candidates yet. Invite them above.
        </p>
      ) : (
        <div className="overflow-hidden rounded-xl border bg-card">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Candidate</TableHead>
                <TableHead>Status</TableHead>
                <TableHead>Started</TableHead>
                <TableHead>Submitted</TableHead>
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
                  <TableCell className="text-muted-foreground">{row.startedAt ? formatDateTime(row.startedAt) : '—'}</TableCell>
                  <TableCell className="text-muted-foreground">
                    {row.submittedAt ? formatDateTime(row.submittedAt) : '—'}
                    {row.autoSubmitted && <span className="ml-1 text-xs">(time ran out)</span>}
                  </TableCell>
                  <TableCell className="text-right tabular-nums">
                    {row.score === null ? '—' : `${Number(row.score)} / ${formatPoints(row.maxScore)}`}
                  </TableCell>
                  <TableCell className="text-right">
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
