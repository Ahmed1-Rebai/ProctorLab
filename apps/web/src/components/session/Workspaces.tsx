import { CpuIcon, FlameIcon } from 'lucide-react'
import { toast } from 'sonner'
import { usePrewarm, useSessionWorkspaces } from '@/api/queries'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@proctorlab/ui/components/card'
import { formatDateTime } from '@proctorlab/ui/lib/format'
import { Progress } from '@proctorlab/ui/components/progress'

/**
 * For a session whose exam has a coding task: how many workspaces are warm, starting or in use, and
 * the capacity of the machine that runs them. Workspaces start by themselves 15 minutes before the
 * session; the button starts them now.
 */
export function Workspaces({ sessionId, live, canPrewarm }: { sessionId: string; live: boolean; canPrewarm: boolean }) {
  const { data } = useSessionWorkspaces(sessionId, true, live)
  const prewarm = usePrewarm(sessionId)
  if (!data?.coding) return null
  const percent = Math.min(100, (data.capacity.used / Math.max(1, data.capacity.limit)) * 100)

  return (
    <Card data-testid="workspaces">
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><CpuIcon className="size-5" /> Workspaces</CardTitle>
        <CardDescription>
          Each candidate codes in their own VS Code without internet. Workspaces are light: their code runs on a pool of
          machines shared by everyone, so a whole class fits where one big machine per candidate would not.
        </CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        <dl className="grid grid-cols-2 gap-4 sm:grid-cols-5">
          {[
            ['Invited', data.invited],
            ['Warm', data.warm],
            ['Starting', data.provisioning],
            ['In use', data.inUse],
            ['Closed', data.frozen],
          ].map(([label, value]) => (
            <div key={label}>
              <dt className="text-xs text-muted-foreground">{label}</dt>
              <dd className="text-2xl font-semibold tabular-nums">{value}</dd>
            </div>
          ))}
        </dl>
        <div className="space-y-1">
          <div className="flex justify-between text-xs text-muted-foreground">
            <span>Capacity</span>
            <span>{data.capacity.used} of {data.capacity.limit} workspaces</span>
          </div>
          <Progress value={percent} className="h-1.5" />
        </div>
        {data.failed > 0 && <Badge variant="outline" className="border-destructive/50 text-destructive">{data.failed} failed to start</Badge>}
        {canPrewarm && (
          <div className="flex flex-wrap items-center gap-3">
            <Button variant="outline" disabled={prewarm.isPending}
              onClick={() => prewarm.mutate(undefined, {
                onSuccess: (result) => toast.success(result.created > 0 ? `Starting ${result.created} workspaces` : 'Every candidate already has a workspace waiting'),
                onError: (error) => toast.error(error.message),
              })}>
              <FlameIcon /> {prewarm.isPending ? 'Starting…' : 'Start workspaces now'}
            </Button>
            <span className="text-sm text-muted-foreground">
              {data.prewarmedAt ? `Prepared ${formatDateTime(data.prewarmedAt)}.` : 'They start by themselves 15 minutes before the session.'}
            </span>
          </div>
        )}
      </CardContent>
    </Card>
  )
}
