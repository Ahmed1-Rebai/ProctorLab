import type { ReactNode } from 'react'
import type { Me } from '@/api/queries'
import { useMe } from '@/api/queries'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Skeleton } from '@proctorlab/ui/components/skeleton'

/** Teachers and institution administrators author exams. */
export const isStaff = (me: Me) => me.roles.some((role) => role === 'teacher' || role === 'admin')

/** Proctors watch sessions live, as teachers and administrators do. */
export const canProctor = (me: Me) => me.roles.some((role) => role === 'teacher' || role === 'admin' || role === 'proctor')

export function RequireProctor({ children }: { children: ReactNode }) {
  const { data: me, error, isPending } = useMe()
  if (isPending) return <Skeleton className="h-40 w-full" />
  if (error) return <ProblemMessage error={error} />
  if (!canProctor(me)) return <p className="text-muted-foreground">The live dashboard is for proctors and teachers.</p>
  return children
}

export function RequireStaff({ children }: { children: ReactNode }) {
  const { data: me, error, isPending } = useMe()
  if (isPending) return <Skeleton className="h-40 w-full" />
  if (error) return <ProblemMessage error={error} />
  if (!isStaff(me)) {
    return <p className="text-muted-foreground">Exams are managed by teachers. Ask your teacher for access.</p>
  }
  return children
}
