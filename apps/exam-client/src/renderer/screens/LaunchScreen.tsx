import { Card, CardContent } from '@proctorlab/ui/components/card'
import { CircleAlertIcon, LoaderIcon, MonitorCheckIcon } from 'lucide-react'
import type { LaunchState } from '../../shared/ipc'

const HOW_TO_OPEN = 'Sign in on the ProctorLab website, go to My exams and click “Open in Secure Client”.'

/** Before the exam is known: waiting for a link, connecting, or a link that did not work. */
export function LaunchScreen({ state }: { state: LaunchState }) {
  return (
    <Card className="mx-auto mt-10 max-w-lg">
      <CardContent className="flex flex-col items-center gap-4 py-10 text-center">
        {state.status === 'connecting' ? (
          <>
            <LoaderIcon className="size-10 animate-spin text-primary" />
            <h1 className="text-xl font-semibold">Opening your exam…</h1>
          </>
        ) : state.status === 'error' ? (
          <>
            <CircleAlertIcon className="size-10 text-destructive" />
            <div className="space-y-2">
              <h1 className="text-xl font-semibold">{state.title}</h1>
              <p className="text-sm text-muted-foreground">{state.message}</p>
            </div>
          </>
        ) : (
          <>
            <MonitorCheckIcon className="size-10 text-primary" />
            <div className="space-y-2">
              <h1 className="text-xl font-semibold">Open your exam from the website</h1>
              <p className="text-sm text-muted-foreground">{HOW_TO_OPEN}</p>
            </div>
          </>
        )}
      </CardContent>
    </Card>
  )
}
