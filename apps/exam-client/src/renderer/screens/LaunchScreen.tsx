import { CircleAlertIcon, LoaderIcon, MonitorCheckIcon } from 'lucide-react'
import type { LaunchState } from '../../shared/ipc'

const HOW_TO_OPEN = 'Sign in on the ProctorLab website, go to My exams and click “Open in Secure Client”.'

/** Before the exam is known: waiting for a link, connecting, or a link that did not work. */
export function LaunchScreen({ state }: { state: LaunchState }) {
  return (
    <div className="sheet mx-auto mt-10 max-w-lg">
      <div className="flex flex-col items-center gap-5 px-6 py-12 text-center">
        {state.status === 'connecting' ? (
          <>
            <LoaderIcon className="size-10 animate-spin text-primary" />
            <h1 className="text-xl font-semibold tracking-tight">Opening your exam…</h1>
          </>
        ) : state.status === 'error' ? (
          <>
            <span className="grid size-14 place-items-center rounded-full bg-destructive/10 text-destructive"><CircleAlertIcon className="size-7" aria-hidden /></span>
            <div className="space-y-2">
              <h1 className="text-xl font-semibold tracking-tight">{state.title}</h1>
              <p className="text-sm text-muted-foreground">{state.message}</p>
            </div>
          </>
        ) : (
          <>
            <span className="grid size-14 place-items-center rounded-full bg-accent text-primary"><MonitorCheckIcon className="size-7" aria-hidden /></span>
            <div className="space-y-2">
              <h1 className="text-xl font-semibold tracking-tight">Open your exam from the website</h1>
              <p className="text-sm text-muted-foreground">{HOW_TO_OPEN}</p>
            </div>
          </>
        )}
      </div>
    </div>
  )
}
