import type { Seat } from '@/api/queries'

/** Seat colours: green, orange, red. */
export const LEVEL_STYLE: Record<Seat['level'], { ring: string; badge: string; label: string }> = {
  LOW: { ring: 'border-success/40', badge: 'bg-success/15 text-success', label: 'Low risk' },
  MEDIUM: { ring: 'border-amber-500/70 bg-amber-500/5', badge: 'bg-amber-500/20 text-amber-600 dark:text-amber-400', label: 'Medium risk' },
  HIGH: { ring: 'border-destructive bg-destructive/5', badge: 'bg-destructive/15 text-destructive', label: 'High risk' },
}

export const SEAT_STATUS: Record<Seat['status'], string> = {
  NOT_STARTED: 'Not started',
  CHECKING_IN: 'Checking in',
  CHECK_IN_WAITING: 'Check-in to review',
  IN_PROGRESS: 'Taking the exam',
  SUBMITTED: 'Submitted',
  TERMINATED: 'Ended by proctor',
}

/** Whether the candidate is between starting and finishing. */
export const isRunning = (seat: Seat) => seat.status === 'CHECKING_IN' || seat.status === 'CHECK_IN_WAITING' || seat.status === 'IN_PROGRESS'
