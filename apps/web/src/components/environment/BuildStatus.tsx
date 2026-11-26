import { Badge } from '@proctorlab/ui/components/badge'
import { CheckCircle2Icon, CircleXIcon, LoaderIcon } from 'lucide-react'
import type { BuildView } from '@/api/queries'

const STATUS = {
  QUEUED: { label: 'Waiting for the runner', variant: 'outline' },
  RUNNING: { label: 'Building', variant: 'info' },
  SUCCEEDED: { label: 'Ready', variant: 'success' },
  FAILED: { label: 'Build failed', variant: 'destructive' },
} as const

export function BuildStatus({ build }: { build: BuildView | null | undefined }) {
  if (!build) return <Badge variant="outline">Not built yet</Badge>
  const { label, variant } = STATUS[build.status]
  return (
    <Badge variant={variant} data-build-status={build.status}>
      {build.status === 'SUCCEEDED' && <CheckCircle2Icon />}
      {build.status === 'FAILED' && <CircleXIcon />}
      {(build.status === 'QUEUED' || build.status === 'RUNNING') && <LoaderIcon className="animate-spin" />}
      {label}
    </Badge>
  )
}
