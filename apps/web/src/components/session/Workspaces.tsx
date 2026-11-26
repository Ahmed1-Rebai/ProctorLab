import { FlameIcon } from 'lucide-react'
import { toast } from 'sonner'
import { usePrewarm, useSessionWorkspaces } from '@/api/queries'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Section } from '@proctorlab/ui/components/Section'
import { Stat, StatRow } from '@proctorlab/ui/components/Stat'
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
    <Section id="session-workspaces" title="Workspaces"
      description="Each candidate codes in their own VS Code without internet. They start by themselves 15 minutes before the session.">
      <div data-testid="workspaces" className="space-y-4">
        <StatRow>
          <Stat label="Invited" value={data.invited} />
          <Stat label="Warm" value={data.warm} hint="started, waiting" />
          <Stat label="Starting" value={data.provisioning} />
          <Stat label="In use" value={data.inUse} />
          <Stat label="Closed" value={data.frozen} hint="saved" />
          <Stat label="Capacity" value={<>{data.capacity.used}<span className="text-base font-normal text-muted-foreground"> of {data.capacity.limit}</span></>}
            hint={<Progress value={percent} className="mt-1.5 h-1.5" aria-label="Workspaces in use" />} />
        </StatRow>
        {data.failed > 0 && <Badge variant="destructive">{data.failed} failed to start</Badge>}
        {canPrewarm && (
          <div className="flex flex-wrap items-center gap-3">
            <Button variant="outline" disabled={prewarm.isPending}
              onClick={() => prewarm.mutate(undefined, {
                onSuccess: (result) => toast.success(result.created > 0 ? `Starting ${result.created} workspaces` : 'Every candidate already has a workspace waiting'),
                onError: (error) => toast.error(error.message),
              })}>
              <FlameIcon /> {prewarm.isPending ? 'Starting…' : 'Start workspaces now'}
            </Button>
            {data.prewarmedAt && <span className="text-sm text-muted-foreground">Prepared {formatDateTime(data.prewarmedAt)}.</span>}
          </div>
        )}
      </div>
    </Section>
  )
}
