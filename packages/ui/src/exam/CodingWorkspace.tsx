import {
  ApiError,
  isOpenRun,
  useOpenWorkspace,
  useRunDetails,
  useRuns,
  useStartRun,
  useWorkspace,
  useQuestionImage,
  useWorkspaceToken,
  type Question,
  type RunDetails,
  type RunKind,
} from '@proctorlab/api-client'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { QuestionPicture } from '@proctorlab/ui/exam/QuestionPicture'
import { formatPoints } from '@proctorlab/ui/lib/format'
import { cn } from '@proctorlab/ui/lib/utils'
import { CircleAlertIcon, FlaskConicalIcon, LoaderIcon, PlayIcon, RefreshCwIcon } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { toast } from 'sonner'

/** Turns a workspace's path and token into the address of the IDE frame. */
export type IdeUrl = (path: string, token: string) => Promise<string>

/**
 * The web app lets the gateway trade the token for a cookie on the first visit, so the frame needs
 * nothing else. (The Secure Client's main process adds the token to the IDE's requests itself.)
 */
export const cookieIdeUrl: IdeUrl = async (path, token) => `${path}?token=${encodeURIComponent(token)}`

type Props = {
  attemptId: string
  question: Question
  number: number
  ideUrl?: IdeUrl
}

/**
 * A coding task: the candidate's own VS Code (in a frame) and the buttons that run the code. The IDE is
 * only an editor; Run and Test execute in a pool of sandboxes shared by every candidate, so a run may
 * wait a few seconds for a free slot when many people run code at once.
 */
export function CodingWorkspace({ attemptId, question, number, ideUrl = cookieIdeUrl }: Props) {
  const workspace = useWorkspace(attemptId)
  const picture = useQuestionImage(attemptId, question.id, question.hasImage)
  const open = useOpenWorkspace(attemptId)
  const token = useWorkspaceToken(attemptId)
  const [frameUrl, setFrameUrl] = useState<string>()
  const [frameVersion, setFrameVersion] = useState(0)
  const asked = useRef(false)

  const status = workspace.data?.status
  const path = workspace.data?.path
  // It was open (the frame has an address) and is being provisioned again: its container was lost.
  const restarting = status === 'PROVISIONING' && frameUrl !== undefined

  // Start (or get) the workspace once when the screen opens.
  useEffect(() => {
    if (!asked.current && workspace.isSuccess && (workspace.data === null || workspace.data.status === 'FAILED')) {
      asked.current = true
      open.mutate()
    }
  }, [workspace.isSuccess, workspace.data, open])

  // When it is ready, ask for a token and point the frame at it.
  useEffect(() => {
    if (status !== 'READY' || !path || frameUrl) return
    token.mutateAsync().then((t) => ideUrl(t.path, t.token)).then(setFrameUrl).catch(() => undefined)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [status, path, frameUrl])

  function tryAgain() {
    asked.current = true
    setFrameUrl(undefined)
    open.mutate()
  }

  const failure = workspace.error ?? open.error ?? token.error
  return (
    <section className="space-y-3 rounded-xl border bg-card p-5" aria-label={`Question ${number}: coding task`}>
      <div className="flex items-start gap-4">
        <span className="grid size-7 shrink-0 place-items-center rounded-md bg-accent text-sm font-semibold">{number}</span>
        <p className="flex-1 font-medium whitespace-pre-line">{question.prompt}</p>
        <Badge variant="secondary">{formatPoints(question.points)}</Badge>
      </div>
      {question.hasImage && (
        <div className="pl-11">
          <QuestionPicture src={picture.data} loading={picture.isPending} failed={picture.isError} label={`Picture for question ${number}`} />
        </div>
      )}

      {frameUrl && status === 'READY' ? (
        <>
          <RunBar attemptId={attemptId} onReload={() => setFrameVersion((v) => v + 1)} />
          <iframe key={frameVersion} src={frameUrl} title="Your workspace" data-testid="ide-frame"
            className="h-[calc(100vh-17rem)] min-h-[480px] w-full rounded-lg border bg-background" />
          <RunOutput attemptId={attemptId} />
        </>
      ) : (
        <div className="grid min-h-60 place-items-center rounded-lg border border-dashed bg-muted/40 p-8 text-center">
          {failure ? (
            <div className="space-y-4">
              <ProblemMessage error={failure} />
              <Button variant="outline" onClick={tryAgain}><RefreshCwIcon /> Try again</Button>
            </div>
          ) : status === 'FAILED' ? (
            <div className="space-y-4">
              <p className="flex items-center justify-center gap-2 text-destructive"><CircleAlertIcon className="size-4" /> {workspace.data?.error ?? 'Your workspace did not start.'}</p>
              <Button variant="outline" onClick={tryAgain}><RefreshCwIcon /> Try again</Button>
            </div>
          ) : status === 'FREEZING' || status === 'FROZEN' ? (
            <p className="text-muted-foreground">Your workspace was saved and closed.</p>
          ) : (
            <p className="flex items-center gap-2 text-muted-foreground" role="status" data-testid={restarting ? 'workspace-restarting' : undefined}>
              <LoaderIcon className="size-4 animate-spin" />
              {restarting
                ? 'Your workspace stopped unexpectedly. It is starting again with your last automatic save (at most a few minutes old).'
                : status === 'READY' ? 'Opening your editor…' : 'Starting your workspace… this usually takes a few seconds.'}
            </p>
          )}
        </div>
      )}
      <p className="text-xs text-muted-foreground">
        Your files are saved automatically, and the workspace has no internet access. Use <strong>Run</strong> and <strong>Run tests</strong> to
        execute your code: it runs on shared computers, so it may wait a moment when many people run code at once.
      </p>
    </section>
  )
}

function RunBar({ attemptId, onReload }: { attemptId: string; onReload: () => void }) {
  const runs = useRuns(attemptId)
  const start = useStartRun(attemptId)
  const busy = start.isPending || (runs.data?.some(isOpenRun) ?? false)

  function run(kind: RunKind) {
    start.mutate(kind, {
      onError: (error) => {
        // "Slow down" and "already running" are not worth a red message.
        if (error instanceof ApiError && (error.status === 429 || error.status === 409)) toast.message(error.message)
        else toast.error(error.message)
      },
    })
  }

  return (
    <div className="flex flex-wrap items-center gap-2">
      <Button size="sm" onClick={() => run('RUN')} disabled={busy}><PlayIcon /> Run</Button>
      <Button size="sm" variant="outline" onClick={() => run('TEST')} disabled={busy}><FlaskConicalIcon /> Run tests</Button>
      <Button size="sm" variant="ghost" className="ml-auto" onClick={onReload} aria-label="Reload the editor"><RefreshCwIcon /> Reload editor</Button>
    </div>
  )
}

const OUTCOMES: Record<RunDetails['run']['status'], { label: string; tone: string }> = {
  QUEUED: { label: 'Waiting for a free slot…', tone: 'text-muted-foreground' },
  RUNNING: { label: 'Running…', tone: 'text-muted-foreground' },
  SUCCEEDED: { label: 'Succeeded', tone: 'text-success' },
  FAILED: { label: 'Failed', tone: 'text-destructive' },
  TIMED_OUT: { label: 'Stopped: too slow', tone: 'text-destructive' },
  OUT_OF_MEMORY: { label: 'Stopped: too much memory', tone: 'text-destructive' },
  ERROR: { label: 'Could not run', tone: 'text-destructive' },
}

const seconds = (ms: number | null | undefined) => (ms === null || ms === undefined ? undefined : `${(ms / 1000).toFixed(ms < 10_000 ? 1 : 0)} s`)

/** The output of the latest run. */
function RunOutput({ attemptId }: { attemptId: string }) {
  const runs = useRuns(attemptId)
  const latest = runs.data?.[0]
  const details = useRunDetails(attemptId, latest?.id)
  if (!latest) {
    return <p className="rounded-lg border bg-muted/40 px-3 py-2 text-sm text-muted-foreground">The output of your runs appears here.</p>
  }
  const run = details.data?.run ?? latest
  const outcome = OUTCOMES[run.status]
  return (
    <div className="space-y-2" data-testid="run-output" data-status={run.status} data-run-id={run.id}>
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm">
        <span className="font-medium">{run.kind === 'TEST' ? 'Tests' : 'Run'}</span>
        <span className={cn('inline-flex items-center gap-1 font-medium', outcome.tone)}>
          {isOpenRun(run) && <LoaderIcon className="size-3 animate-spin" />} {outcome.label}
          {run.status === 'FAILED' && run.exitCode !== null && run.exitCode !== undefined ? ` (exit code ${run.exitCode})` : ''}
        </span>
        {run.queuedMillis !== null && run.queuedMillis !== undefined && (
          <span className="text-xs text-muted-foreground">waited {seconds(run.queuedMillis)}{run.runMillis != null ? ` · ran ${seconds(run.runMillis)}` : ''}</span>
        )}
      </div>
      {run.error && <p className="text-sm text-destructive">{run.error}</p>}
      <pre className="max-h-64 overflow-auto rounded-lg border bg-muted/40 p-3 font-mono text-xs whitespace-pre-wrap" aria-label="Output">
        {details.data?.output || (isOpenRun(run) ? '' : '(no output)')}
        {run.truncated && '\n… output cut'}
      </pre>
    </div>
  )
}
