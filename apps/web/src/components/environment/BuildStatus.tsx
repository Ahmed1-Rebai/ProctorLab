import { Badge } from '@proctorlab/ui/components/badge'
import { CheckCircle2Icon, CircleXIcon, LoaderIcon } from 'lucide-react'
import type { BuildView } from '@/api/queries'

const STATUS = {
  QUEUED: { label: 'Waiting for the runner', variant: 'outline' },
  RUNNING: { label: 'Building', variant: 'secondary' },
  SUCCEEDED: { label: 'Ready', variant: 'default' },
  FAILED: { label: 'Failed', variant: 'outline' },
} as const

export function BuildStatus({ build }: { build: BuildView | null | undefined }) {
  if (!build) return <Badge variant="outline">Not built yet</Badge>
  const { label, variant } = STATUS[build.status]
  return (
    <Badge variant={variant} data-build-status={build.status} className={build.status === 'FAILED' ? 'border-destructive/50 text-destructive' : undefined}>
      {build.status === 'SUCCEEDED' && <CheckCircle2Icon />}
      {build.status === 'FAILED' && <CircleXIcon />}
      {(build.status === 'QUEUED' || build.status === 'RUNNING') && <LoaderIcon className="animate-spin" />}
      {label}
    </Badge>
  )
}
