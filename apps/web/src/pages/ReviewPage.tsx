import { ChevronLeftIcon, RotateCcwIcon } from 'lucide-react'
import { Link, useParams } from 'react-router'
import { toast } from 'sonner'
import { useRejudge, useReview } from '@/api/queries'
import { TestList } from '@/components/exam/TestList'
import { formatDateTime, formatPoints } from '@/components/format'
import { CodeReview } from '@/components/session/CodeReview'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Skeleton } from '@proctorlab/ui/components/skeleton'

/** A candidate's coding task as a teacher reviews it: the hidden tests they passed, and their code against the starter project. */
export function ReviewPage() {
  const { sessionId = '', attemptId = '' } = useParams()
  const { data: review, error, isPending } = useReview(attemptId)
  const rejudge = useRejudge(sessionId, attemptId)

  if (isPending) return <Skeleton className="h-64 w-full" />
  if (error) {
    return (
      <div className="space-y-4">
        <ProblemMessage error={error} />
        <Button asChild variant="outline"><Link to={`/sessions/${sessionId}`}>Back to the session</Link></Button>
      </div>
    )
  }

  const grading = review.grading
  return (
    <div className="space-y-8">
      <Link to={`/sessions/${sessionId}`} className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
        <ChevronLeftIcon className="size-4" /> Session
      </Link>

      <header className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-1">
          <h1 className="text-2xl font-semibold tracking-tight">{review.name ?? review.email}</h1>
          <p className="text-sm text-muted-foreground">
            {review.name && <>{review.email} · </>}
            {review.submittedAt ? `submitted ${formatDateTime(review.submittedAt)}` : 'not submitted yet'}
          </p>
        </div>
        <div className="flex items-center gap-3">
          <p className="text-3xl font-semibold tabular-nums" data-testid="review-score">
            {review.score === null ? '—' : Number(review.score)} <span className="text-lg font-normal text-muted-foreground">/ {formatPoints(review.maxScore)}</span>
          </p>
          <Button variant="outline" size="sm" disabled={rejudge.isPending || grading?.status === 'QUEUED'}
            onClick={() => rejudge.mutate(undefined, { onError: (e) => toast.error(e.message), onSuccess: () => toast.success('Grading again') })}>
            <RotateCcwIcon /> Grade again
          </Button>
        </div>
      </header>

      <section className="space-y-3">
        <h2 className="flex items-center gap-2 text-lg font-semibold">
          Hidden tests
          {grading?.status === 'GRADED' && <Badge variant="secondary" data-testid="review-tests">{grading.passed} of {grading.total} passed</Badge>}
          {grading?.status === 'QUEUED' && <Badge variant="outline">Being graded…</Badge>}
          {grading?.status === 'ERROR' && <Badge variant="outline" className="border-destructive/50 text-destructive">Could not be graded</Badge>}
        </h2>
        {!grading && <p className="text-sm text-muted-foreground">The coding task is graded right after the candidate's workspace is saved at the end of the exam.</p>}
        {grading?.error && <p className="text-sm text-destructive">{grading.error}</p>}
        {grading && grading.tests.length > 0 && <TestList tests={grading.tests} />}
        {grading && grading.log && grading.status === 'GRADED' && grading.passed === 0 && (
          <details>
            <summary className="cursor-pointer text-sm text-muted-foreground">Output of the test tool</summary>
            <pre className="mt-2 max-h-64 overflow-auto rounded-lg border bg-muted/40 p-3 font-mono text-xs whitespace-pre-wrap">{grading.log}</pre>
          </details>
        )}
      </section>

      <section className="space-y-3">
        <h2 className="text-lg font-semibold">Code</h2>
        {review.filesAvailable
          ? <CodeReview files={review.files} />
          : <p className="text-sm text-muted-foreground">The files are available once the workspace was saved at the end of the exam.</p>}
      </section>
    </div>
  )
}
