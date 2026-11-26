import { Logo } from '@proctorlab/ui/brand/Logo'
import { ShieldCheckIcon } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { LaunchState } from '../shared/ipc'
import { SystemCheckScreen } from './screens/SystemCheckScreen'
import { ExamScreen } from './screens/ExamScreen'
import { LaunchScreen } from './screens/LaunchScreen'

/** Launch link → system check and access code → exam. */
export function App() {
  const launch = useLaunchState()
  const [attemptId, setAttemptId] = useState<string>()

  // A new link (another exam, or the same one opened again) starts over from the check.
  useEffect(() => { if (launch.status !== 'connected') setAttemptId(undefined) }, [launch])

  return (
    <div className="flex min-h-svh flex-col">
      <header className="border-b bg-card">
        <div className="mx-auto flex h-14 max-w-5xl items-center justify-between px-4">
          <Logo className="h-7" />
          <span className="inline-flex items-center gap-1.5 text-sm font-medium text-muted-foreground">
            <ShieldCheckIcon className="size-4 text-primary" aria-hidden /> Secure Client
          </span>
        </div>
      </header>
      <main className="mx-auto w-full max-w-5xl flex-1 px-4 py-8">
        {launch.status !== 'connected' ? <LaunchScreen state={launch} />
          : attemptId ? <ExamScreen attemptId={attemptId} />
          : <SystemCheckScreen onStarted={setAttemptId} />}
      </main>
    </div>
  )
}

function useLaunchState() {
  const [state, setState] = useState<LaunchState>({ status: 'waiting' })
  useEffect(() => {
    // Subscribe first, then read the current state, so no change is missed in between.
    const unsubscribe = window.proctorlab.onLaunchState(setState)
    void window.proctorlab.launchState().then(setState)
    return unsubscribe
  }, [])
  return state
}
