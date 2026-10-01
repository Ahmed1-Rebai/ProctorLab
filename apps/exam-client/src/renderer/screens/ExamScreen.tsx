import { attemptKeys, useAttempt } from '@proctorlab/api-client'
import type { Calibration } from '@proctorlab/proctoring/gaze'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { ExamRunner } from '@proctorlab/ui/exam/ExamRunner'
import { useQueryClient } from '@tanstack/react-query'
import { LoaderIcon, LogOutIcon, MonitorXIcon, ShieldCheckIcon, TriangleAlertIcon, VideoOffIcon } from 'lucide-react'
import { useEffect, useRef } from 'react'
import { toast } from 'sonner'
import type { MonitorState } from '../../shared/ipc'
import { appName } from '../../shared/system-check'
import { useCameraProctoring, type CameraStatus } from '../camera-proctoring'
import { useMonitorState } from '../monitor-state'
import { useCheckIn } from '../queries'
import { CheckInFlow } from './CheckInFlow'
import { ProctorMessages } from './ProctorMessages'

/** The workspace's frame: the main process lets that one address through and adds the token to its requests. */
const ideUrl = (path: string, token: string) => window.proctorlab.authorizeWorkspace(path, token)

/**
 * The exam, with the same screen as the web app. While it runs, the computer is locked down and
 * monitored; a second screen or a blocked program hides the questions until it is fixed.
 */
export function ExamScreen({ attemptId }: { attemptId: string }) {
  const queryClient = useQueryClient()
  const { data: attempt } = useAttempt(attemptId)
  const monitor = useMonitorState()
  const status = attempt?.status

  // Locked down and monitored from the check-in to the end of the exam.
  useEffect(() => {
    if (status === 'CHECKING_IN' || status === 'IN_PROGRESS') void window.proctorlab.startExam(attemptId)
    if (status === 'SUBMITTED' || status === 'TERMINATED') void window.proctorlab.finishExam()
  }, [status, attemptId])

  // Monitoring stops when the server refuses more events: the time is up or it was submitted.
  useEffect(() => {
    if (monitor.status === 'stopped' && status === 'IN_PROGRESS') void queryClient.invalidateQueries({ queryKey: attemptKeys.attempt(attemptId) })
  }, [monitor.status, status, attemptId, queryClient])

  useEffect(() => window.proctorlab.onCloseRefused(() => {
    toast.warning('Submit your exam before closing the Secure Client.')
  }), [])

  const running = status === 'IN_PROGRESS'
  const checkIn = useCheckIn(attemptId)
  const calibration = (checkIn.data?.calibration ?? undefined) as Calibration | undefined
  // The camera is watched once monitoring runs (so its events can be sent), with the calibration.
  const camera = useCameraProctoring(running && monitor.status === 'connected' && !checkIn.isPending, calibration)
  if (status === 'CHECKING_IN') {
    return (
      <>
        <CheckInFlow attemptId={attemptId} />
        <PauseOverlay state={monitor} camera="watching" />
        <ProctorMessages attemptId={attemptId} />
      </>
    )
  }
  return (
    <>
      <ExamRunner attemptId={attemptId} ideUrl={ideUrl}
        headerExtra={running ? <MonitorBadge state={monitor} /> : undefined}
        exitAction={<Button variant="outline" onClick={() => void window.proctorlab.quit()}><LogOutIcon /> Close the Secure Client</Button>} />
      {running && camera.stream && <SelfView stream={camera.stream} />}
      {running && <PauseOverlay state={monitor} camera={camera.status} />}
      <ProctorMessages attemptId={attemptId} />
    </>
  )
}

/** A small mirror image, so the candidate sees what the camera sees. */
function SelfView({ stream }: { stream: MediaStream }) {
  const video = useRef<HTMLVideoElement>(null)
  useEffect(() => {
    if (video.current) video.current.srcObject = stream
  }, [stream])
  return (
    <div className="fixed right-4 bottom-4 z-40 overflow-hidden rounded-lg border bg-black shadow-lg" aria-label="Your camera">
      <video ref={video} autoPlay muted playsInline className="block h-24 w-32 -scale-x-100 object-cover" />
    </div>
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

/** Covers the questions while a second screen, a blocked program or a camera problem is present. */
function PauseOverlay({ state, camera }: { state: MonitorState; camera: CameraStatus }) {
  const programs = [...new Set(state.blockedApps.map(appName))]
  const extraScreens = state.displays > 1
  const noCamera = camera === 'unavailable'
  if (!extraScreens && programs.length === 0 && !noCamera) return null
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
          {noCamera && (
            <li className="flex gap-3" data-alert="camera">
              <VideoOffIcon className="mt-0.5 size-4 shrink-0 text-destructive" />
              <span>Your camera stopped. Reconnect it and close any other program using it; the Secure Client tries again every few seconds.</span>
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
