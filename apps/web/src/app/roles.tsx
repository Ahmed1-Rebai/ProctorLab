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
    return <p className="text-muted-foreground">Exams are managed by the people who create them. Ask whoever invited you for access.</p>
  }
  return children
}

export type OrganizationType = 'UNIVERSITY' | 'COMPANY' | 'CERTIFICATION' | 'TRAINER'

/** How each kind of organization names the people who create exams, and those who sit them. */
export const WORDING: Record<OrganizationType, { creator: string; candidate: string; candidates: string }> = {
  UNIVERSITY: { creator: 'Teacher', candidate: 'Student', candidates: 'students' },
  COMPANY: { creator: 'Recruiter', candidate: 'Candidate', candidates: 'candidates' },
  CERTIFICATION: { creator: 'Examiner', candidate: 'Candidate', candidates: 'candidates' },
  TRAINER: { creator: 'Trainer', candidate: 'Learner', candidates: 'learners' },
}

/** The person's role, in their organization's words: Owner, Recruiter, Proctor, Candidate... */
export function roleLabel(me: Me): string | undefined {
  const words = WORDING[(me.organization?.type as OrganizationType | undefined) ?? 'UNIVERSITY']
  if (me.organization?.owner) return 'Owner'
  if (me.roles.includes('admin')) return 'Administrator'
  if (me.roles.includes('teacher')) return words.creator
  if (me.roles.includes('proctor')) return 'Proctor'
  if (me.roles.includes('student')) return words.candidate
  return undefined
}
