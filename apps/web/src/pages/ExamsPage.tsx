import { FilePlus2Icon, PlusIcon } from 'lucide-react'
import { Link, useNavigate } from 'react-router'
import { useExams, useMe } from '@/api/queries'
import { formatDateTime, formatDuration, formatPoints, SECURITY_LEVELS } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@proctorlab/ui/components/table'

export function ExamsPage() {
  const navigate = useNavigate()
  const { data: me } = useMe()
  const { data: exams, error, isPending } = useExams()

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">Exams</h1>
          <p className="text-muted-foreground">Only people from {me?.institution ?? 'your institution'} can see these exams.</p>
        </div>
        <Button asChild>
          <Link to="/exams/new"><PlusIcon /> New exam</Link>
        </Button>
      </div>

      {isPending ? (
        <Skeleton className="h-48 w-full" />
      ) : error ? (
        <ProblemMessage error={error} />
      ) : exams.length === 0 ? (
        <div className="flex flex-col items-center gap-3 rounded-xl border border-dashed bg-card px-6 py-14 text-center">
          <FilePlus2Icon className="size-8 text-muted-foreground" />
          <div>
            <p className="font-medium">No exams yet</p>
            <p className="text-sm text-muted-foreground">Create your first exam, then add its questions.</p>
          </div>
          <Button asChild variant="outline"><Link to="/exams/new">Create an exam</Link></Button>
        </div>
      ) : (
        <div className="overflow-hidden rounded-xl border bg-card">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Title</TableHead>
                <TableHead className="text-right">Questions</TableHead>
                <TableHead className="text-right">Points</TableHead>
                <TableHead>Duration</TableHead>
                <TableHead>Security</TableHead>
                <TableHead>Last change</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {exams.map((exam) => (
                <TableRow key={exam.id} className="cursor-pointer" onClick={() => navigate(`/exams/${exam.id}`)}>
                  <TableCell className="font-medium">
                    <Link to={`/exams/${exam.id}`} className="hover:underline" onClick={(e) => e.stopPropagation()}>
                      {exam.title}
                    </Link>
                  </TableCell>
                  <TableCell className="text-right tabular-nums">{exam.itemCount}</TableCell>
                  <TableCell className="text-right tabular-nums">{formatPoints(exam.totalPoints)}</TableCell>
                  <TableCell>{formatDuration(exam.durationMinutes)}</TableCell>
                  <TableCell><Badge variant="outline">{SECURITY_LEVELS[exam.securityLevel].label}</Badge></TableCell>
                  <TableCell className="text-muted-foreground">{formatDateTime(exam.updatedAt)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}
    </div>
  )
}
