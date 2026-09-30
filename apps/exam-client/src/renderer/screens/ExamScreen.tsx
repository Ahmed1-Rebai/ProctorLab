import { attemptKeys, useAttempt } from '@proctorlab/api-client'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { ExamRunner } from '@proctorlab/ui/exam/ExamRunner'
import { useQueryClient } from '@tanstack/react-query'
import { LoaderIcon, LogOutIcon, MonitorXIcon, ShieldCheckIcon, TriangleAlertIcon } from 'lucide-react'
import { useEffect } from 'react'
import { toast } from 'sonner'
import type { MonitorState } from '../../shared/ipc'
import { appName } from '../../shared/system-check'
import { useMonitorState } from '../monitor-state'

/**
 * The exam, with the same screen as the web app. While it runs, the computer is locked down and
 * monitored; a second screen or a blocked program hides the questions until it is fixed.
 */
export function ExamScreen({ attemptId }: { attemptId: string }) {
  const queryClient = useQueryClient()
  const { data: attempt } = useAttempt(attemptId)
  const monitor = useMonitorState()
  const status = attempt?.status

  useEffect(() => {
    if (status === 'IN_PROGRESS') void window.proctorlab.startExam(attemptId)
    if (status === 'SUBMITTED') void window.proctorlab.finishExam()
  }, [status, attemptId])

  // Monitoring stops when the server refuses more events: the time is up or it was submitted.
  useEffect(() => {
    if (monitor.status === 'stopped' && status === 'IN_PROGRESS') void queryClient.invalidateQueries({ queryKey: attemptKeys.attempt(attemptId) })
  }, [monitor.status, status, attemptId, queryClient])

  useEffect(() => window.proctorlab.onCloseRefused(() => {
    toast.warning('Submit your exam before closing the Secure Client.')
  }), [])

  const running = status === 'IN_PROGRESS'
  return (
    <>
      <ExamRunner attemptId={attemptId}
        headerExtra={running ? <MonitorBadge state={monitor} /> : undefined}
        exitAction={<Button variant="outline" onClick={() => void window.proctorlab.quit()}><LogOutIcon /> Close the Secure Client</Button>} />
      {running && <PauseOverlay state={monitor} />}
    </>
  )
}

function MonitorBadge({ state }: { state: MonitorState }) {
  if (state.status === 'connected') {
    return <Badge variant="secondary" className="gap-1"><ShieldCheckIcon className="text-success" /> Monitored</Badge>
  }
  if (state.status === 'reconnecting') {
    return <Badge variant="outline" className="gap-1 border-destructive/40 text-destructive"><LoaderIcon className="animate-spin" /> Reconnecting…</Badge>
  }
  return <Badge variant="outline" className="gap-1"><LoaderIcon className="animate-spin" /> Starting monitoring…</Badge>
}

/** Covers the questions while a second screen or a blocked program is present. */
function PauseOverlay({ state }: { state: MonitorState }) {
  const programs = [...new Set(state.blockedApps.map(appName))]
  const extraScreens = state.displays > 1
  if (!extraScreens && programs.length === 0) return null
  return (
    <div role="alertdialog" aria-labelledby="pause-title" className="fixed inset-0 z-50 grid place-items-center bg-background/95 p-6 backdrop-blur">
      <div className="w-full max-w-lg space-y-5 rounded-xl border bg-card p-6 shadow-lg">
        <div className="flex items-center gap-3">
          <TriangleAlertIcon className="size-7 shrink-0 text-destructive" />
          <h2 id="pause-title" className="text-lg font-semibold">Your exam is hidden until you fix this</h2>
        </div>
        <ul className="space-y-3 text-sm">
          {extraScreens && (
            <li className="flex gap-3" data-alert="displays">
              <MonitorXIcon className="mt-0.5 size-4 shrink-0 text-destructive" />
              <span>Disconnect the extra screen: {state.displays} screens are connected.</span>
            </li>
          )}
          {programs.length > 0 && (
            <li className="flex gap-3" data-alert="programs">
              <TriangleAlertIcon className="mt-0.5 size-4 shrink-0 text-destructive" />
              <span>Quit {programs.join(', ')} completely, including from the system tray.</span>
            </li>
          )}
        </ul>
        <p className="rounded-md bg-muted px-3 py-2 text-sm text-muted-foreground">
          The timer keeps running, and this is reported to your proctor. The questions come back as soon as it is fixed.
        </p>
      </div>
    </div>
  )
}
