import type { Seat } from '@/api/queries'

/**
 * A seat's risk, as a proctor reads it: green is fine, amber is worth a look, red needs you now. The colour is the
 * seat's left edge and its score; the label says it in words for those who cannot tell the colours apart.
 */
export const LEVEL_STYLE: Record<Seat['level'], { edge: string; card: string; badge: string; label: string }> = {
  LOW: { edge: 'bg-success', card: '', badge: 'bg-success/12 text-success', label: 'Low risk' },
  MEDIUM: { edge: 'bg-warning', card: 'bg-warning/5', badge: 'bg-warning/15 text-warning', label: 'Medium risk' },
  HIGH: { edge: 'bg-destructive', card: 'bg-destructive/5 ring-1 ring-destructive/40', badge: 'bg-destructive/15 text-destructive', label: 'High risk' },
}

const LEVEL_ORDER: Record<Seat['level'], number> = { HIGH: 0, MEDIUM: 1, LOW: 2 }
const STATUS_ORDER: Record<Seat['status'], number> = {
  CHECK_IN_WAITING: 0, IN_PROGRESS: 1, CHECKING_IN: 2, NOT_STARTED: 3, SUBMITTED: 4, TERMINATED: 5,
}

/** Who a proctor should look at first: the highest risk, then those waiting for a decision, then the rest. */
export function byAttention(a: Seat, b: Seat) {
  const running = Number(isRunning(b)) - Number(isRunning(a))
  if (running) return running
  return LEVEL_ORDER[a.level] - LEVEL_ORDER[b.level] || STATUS_ORDER[a.status] - STATUS_ORDER[b.status] || b.risk - a.risk
}

/** A seat the proctor has something to do about: a flag level above green, or a check-in to review. */
export const needsAttention = (seat: Seat) =>
  seat.attemptId != null && isRunning(seat) && (seat.level !== 'LOW' || seat.status === 'CHECK_IN_WAITING')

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

/** Where a candidate who is checking in has got to with their phone. */
export function phoneStep(phone: NonNullable<Seat['phone']>) {
  if (!phone.paired) return 'Phone not connected yet'
  if (phone.finished) return 'Phone done: face and calibration'
  return `On the phone: ${phone.done} done${phone.toRetake ? `, ${phone.toRetake} to take again` : ''}`
}
