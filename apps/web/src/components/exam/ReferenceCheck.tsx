import { plural } from '@/components/format'
import { CheckCircle2Icon, CircleAlertIcon, FlaskConicalIcon, LoaderIcon } from 'lucide-react'
import { toast } from 'sonner'
import { useCheckReference, useReferenceCheck, type ItemView } from '@/api/queries'
import { TestList } from '@/components/exam/TestList'
import { Button } from '@proctorlab/ui/components/button'

/**
 * Whether the coding task's hidden tests all pass against the teacher's reference solution: the check
 * runs in the pool, and a session can only be scheduled once it passes. Changing the tests, the
 * solution or the environment makes the last check stale.
 */
export function ReferenceCheck({ examId, item }: { examId: string; item: ItemView }) {
  const { data } = useReferenceCheck(examId, item.id)
  const check = useCheckReference(examId, item.id)
  const grading = data?.grading
  const running = grading?.status === 'QUEUED' || check.isPending
  const allPass = grading?.status === 'GRADED' && grading.total !== null && grading.total !== undefined && grading.total > 0 && grading.passed === grading.total

  let summary
  if (!grading) {
    summary = <span className="text-muted-foreground">Not checked yet: a session cannot be scheduled before the tests pass against your solution.</span>
  } else if (grading.status === 'QUEUED') {
    summary = <span className="inline-flex items-center gap-1 text-muted-foreground"><LoaderIcon className="size-4 animate-spin" /> Running the hidden tests against your solution…</span>
  } else if (grading.status === 'ERROR') {
    summary = <span className="inline-flex items-center gap-1 text-destructive"><CircleAlertIcon className="size-4" /> The check could not run: {grading.error}</span>
  } else if (allPass && data?.current) {
    summary = <span className="inline-flex items-center gap-1 text-success" data-check="passed"><CheckCircle2Icon className="size-4" /> All {grading.total} hidden tests pass with your solution.</span>
  } else if (allPass) {
    summary = <span className="inline-flex items-center gap-1 text-destructive"><CircleAlertIcon className="size-4" /> The tests, the solution or the environment changed since the last check: check again.</span>
  } else {
    summary = <span className="inline-flex items-center gap-1 text-destructive" data-check="failed"><CircleAlertIcon className="size-4" /> Only {grading.passed} of {grading.total} hidden tests pass with your solution{data?.current ? '' : ' (before your last change)'}.</span>
  }

  return (
    <div className="space-y-3" data-testid="reference-check">
      <p className="text-sm text-muted-foreground">
        {plural(Object.keys(item.content.type === 'CODING' ? item.content.hiddenTests : {}).length, 'hidden test file')} and{' '}
        {plural(Object.keys(item.content.type === 'CODING' ? item.content.solution : {}).length, 'solution file')}
      </p>
      <div className="flex flex-wrap items-center gap-3 text-sm">
        <Button variant="outline" size="sm" disabled={running}
          onClick={() => check.mutate(undefined, { onError: (e) => toast.error(e.message) })}>
          <FlaskConicalIcon /> Check the hidden tests
        </Button>
        {summary}
      </div>
      {grading && grading.status === 'GRADED' && grading.tests.length > 0 && (
        <details>
          <summary className="cursor-pointer text-sm text-muted-foreground">Results of the last check ({grading.passed} of {grading.total})</summary>
          <div className="mt-2"><TestList tests={grading.tests} /></div>
        </details>
      )}
      {grading && grading.log && grading.status === 'GRADED' && grading.passed !== grading.total && grading.tests.every((t) => t.status === 'FAILED') && (
        <pre className="max-h-48 overflow-auto rounded-lg border bg-muted/40 p-3 font-mono text-xs whitespace-pre-wrap">{grading.log}</pre>
      )}
    </div>
  )
}
