import { ApiError, attemptKeys, useAttempt, useSaveAnswer, useSubmitAttempt, type AttemptView } from '@proctorlab/api-client'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from '@proctorlab/ui/components/alert-dialog'
import { Button } from '@proctorlab/ui/components/button'
import { Card, CardContent } from '@proctorlab/ui/components/card'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Progress } from '@proctorlab/ui/components/progress'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { CodingWorkspace, type IdeUrl } from '@proctorlab/ui/exam/CodingWorkspace'
import { QuestionField, type SaveState } from '@proctorlab/ui/exam/QuestionField'
import { formatCountdown, formatDateTime, formatPoints, plural } from '@proctorlab/ui/lib/format'
import { cn } from '@proctorlab/ui/lib/utils'
import { useQueryClient } from '@tanstack/react-query'
import { BanIcon, CheckCircle2Icon, ClockIcon, LoaderIcon, SendIcon } from 'lucide-react'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { toast } from 'sonner'

type Props = {
  attemptId: string
  /** Shown after submitting and on errors: a link back to the exam list, or a button closing the Secure Client. */
  exitAction: ReactNode
  /** Shown next to the timer, e.g. the Secure Client's monitoring status. */
  headerExtra?: ReactNode
  /** How a coding task's IDE frame is addressed; the web app's default lets the gateway keep the token in a cookie. */
  ideUrl?: IdeUrl
}

/**
 * Taking an exam: the questions, a countdown set by the server's clock, answers saved as they
 * change, and the score once submitted. Used by the web app and the Secure Client.
 */
export function ExamRunner({ attemptId, exitAction, headerExtra, ideUrl }: Props) {
  const { data: attempt, error, isPending, dataUpdatedAt } = useAttempt(attemptId)

  if (isPending) return <Skeleton className="h-96 w-full" />
  if (error) {
    return (
      <div className="space-y-4">
        <ProblemMessage error={error} />
        {exitAction}
      </div>
    )
  }
  if (attempt.status === 'SUBMITTED' || attempt.status === 'TERMINATED') return <Submitted attempt={attempt} exitAction={exitAction} />
  // The server's clock decides: remember how far this computer's clock is from it.
  const clockOffset = Date.parse(attempt.serverTime) - dataUpdatedAt
  return <InProgress key={attempt.id} attempt={attempt} clockOffset={clockOffset} headerExtra={headerExtra} ideUrl={ideUrl} />
}

function InProgress({ attempt, clockOffset, headerExtra, ideUrl }: { attempt: AttemptView; clockOffset: number; headerExtra: ReactNode; ideUrl?: IdeUrl }) {
  const queryClient = useQueryClient()
  const save = useSaveAnswer(attempt.id)
  const submit = useSubmitAttempt(attempt.id)
  const [answers, setAnswers] = useState<Record<string, string[]>>(attempt.answers)
  const [saveStates, setSaveStates] = useState<Record<string, SaveState>>({})
  const [now, setNow] = useState(() => Date.now())
  const autoSubmitted = useRef(false)

  // Only running attempts get here, and they always have a deadline.
  const remaining = Date.parse(attempt.deadline ?? attempt.serverTime) - (now + clockOffset)
  // A coding task has no answer to select: its work is the workspace, saved by itself.
  const choiceQuestions = attempt.questions.filter((q) => q.kind === 'MCQ')
  const answered = choiceQuestions.filter((q) => (answers[q.id] ?? []).length > 0).length

  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])

  // When time runs out, submit once; the server keeps the answers saved before the deadline.
  useEffect(() => {
    if (remaining <= 0 && !autoSubmitted.current) {
      autoSubmitted.current = true
      submit.mutate()
    }
  }, [remaining, submit])

  function change(questionId: string, selected: string[]) {
    setAnswers((current) => ({ ...current, [questionId]: selected }))
    setSaveStates((current) => ({ ...current, [questionId]: 'saving' }))
    save.mutateAsync({ itemId: questionId, selected })
      .then(() => setSaveStates((current) => ({ ...current, [questionId]: 'saved' })))
      .catch((error: unknown) => {
        if (error instanceof ApiError && error.status === 409) {
          // The deadline passed or the exam was submitted elsewhere: show the final state.
          queryClient.invalidateQueries({ queryKey: attemptKeys.attempt(attempt.id) })
          return
        }
        setSaveStates((current) => ({ ...current, [questionId]: 'error' }))
        toast.error(error instanceof Error ? error.message : 'The answer could not be saved.')
      })
  }

  const lowOnTime = remaining < 5 * 60_000
  return (
    <div className="space-y-6">
      <div className="sticky top-0 z-10 -mx-4 border-b bg-background/95 px-4 py-3 backdrop-blur">
        <div className="flex flex-wrap items-center gap-4">
          <div className="min-w-0 flex-1">
            <h1 className="truncate text-lg font-semibold">{attempt.title}</h1>
            <p className="text-xs text-muted-foreground">
              {choiceQuestions.length > 0 ? `${answered} of ${choiceQuestions.length} answered · ` : ''}
              {choiceQuestions.length < attempt.questions.length ? 'your workspace and answers save automatically' : 'answers save automatically'}
            </p>
          </div>
          {headerExtra}
          <div role="timer" aria-live="off"
            className={cn('flex items-center gap-2 rounded-md border px-3 py-1.5 font-mono text-lg tabular-nums',
              lowOnTime && 'border-destructive/40 bg-destructive/10 text-destructive')}>
            <ClockIcon className="size-4" /> {formatCountdown(remaining)}
          </div>
          <AlertDialog>
            <AlertDialogTrigger asChild>
              <Button disabled={submit.isPending}><SendIcon /> {submit.isPending ? 'Submitting…' : 'Submit'}</Button>
            </AlertDialogTrigger>
            <AlertDialogContent>
              <AlertDialogHeader>
                <AlertDialogTitle>Submit your exam?</AlertDialogTitle>
                <AlertDialogDescription>
                  {choiceQuestions.length > 0 && <>You answered {answered} of {plural(choiceQuestions.length, 'question')}. </>}
                  After submitting you cannot change your answers or your code.
                </AlertDialogDescription>
              </AlertDialogHeader>
              <AlertDialogFooter>
                <AlertDialogCancel>Keep working</AlertDialogCancel>
                <AlertDialogAction onClick={() => submit.mutate()}>Submit</AlertDialogAction>
              </AlertDialogFooter>
            </AlertDialogContent>
          </AlertDialog>
        </div>
        <Progress value={(answered / Math.max(1, choiceQuestions.length)) * 100} className="mt-3 h-1" />
      </div>

      {attempt.instructions && (
        <p className="rounded-xl border bg-card p-4 text-sm whitespace-pre-line">{attempt.instructions}</p>
      )}
      {submit.error && !(submit.error instanceof ApiError && submit.error.status === 409) && <ProblemMessage error={submit.error} />}

      {attempt.questions.map((question, index) => question.kind === 'CODING' ? (
        <CodingWorkspace key={question.id} attemptId={attempt.id} question={question} number={index + 1} ideUrl={ideUrl} />
      ) : (
        <QuestionField key={question.id} attemptId={attempt.id} question={question} number={index + 1}
          selected={answers[question.id] ?? []} saveState={saveStates[question.id]}
          onChange={(selected) => change(question.id, selected)} />
      ))}
    </div>
  )
}

function Submitted({ attempt, exitAction }: { attempt: AttemptView; exitAction: ReactNode }) {
  const score = Number(attempt.score ?? 0)
  const percent = attempt.maxScore > 0 ? Math.round((score / attempt.maxScore) * 100) : 0
  // The hidden tests grade a coding task right after the deadline: the score comes a few seconds later.
  const pending = attempt.gradingPending
  return (
    <Card className="mx-auto max-w-lg">
      <CardContent className="flex flex-col items-center gap-4 py-8 text-center">
        {attempt.status === 'TERMINATED'
          ? <BanIcon className="size-10 text-destructive" />
          : <CheckCircle2Icon className="size-10 text-success" />}
        <div className="space-y-1">
          <h1 className="text-xl font-semibold">{attempt.status === 'TERMINATED' ? 'Your exam was ended by the proctor' : 'Exam submitted'}</h1>
          <p className="text-sm text-muted-foreground">{attempt.title}</p>
        </div>
        {pending ? (
          <p className="flex items-center gap-2 rounded-md bg-muted px-3 py-2 text-sm" role="status" data-testid="grading-pending">
            <LoaderIcon className="size-4 animate-spin" /> Your coding task is being graded. Your score appears here in a moment.
          </p>
        ) : (
          <>
            <p className="text-4xl font-semibold tabular-nums" data-testid="final-score">
              {score} <span className="text-xl font-normal text-muted-foreground">/ {formatPoints(attempt.maxScore)}</span>
            </p>
            <p className="text-sm text-muted-foreground">{percent} % · submitted {attempt.submittedAt ? formatDateTime(attempt.submittedAt) : ''}</p>
          </>
        )}
        {attempt.autoSubmitted && (
          <p className="rounded-md bg-muted px-3 py-2 text-sm">Time ran out: the answers you had saved were submitted automatically.</p>
        )}
        {exitAction}
      </CardContent>
    </Card>
  )
}
