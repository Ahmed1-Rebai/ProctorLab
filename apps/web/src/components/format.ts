import type { SecurityLevel, SessionStatus } from '@/api/queries'

export { formatCountdown, formatDateTime, formatDuration, formatPoints, plural } from '@proctorlab/ui/lib/format'

export const SECURITY_LEVELS: Record<SecurityLevel, { label: string; hint: string }> = {
  BROWSER: { label: 'Browser', hint: 'Tab, focus and camera checks in the web browser. For quizzes.' },
  SECURE_CLIENT: {
    label: 'Secure Client',
    hint: 'Desktop app with display, app and virtual-machine checks. For coding and final exams.',
  },
}

export const SESSION_STATUS: Record<SessionStatus, { label: string; variant: 'default' | 'secondary' | 'outline' }> = {
  SCHEDULED: { label: 'Scheduled', variant: 'secondary' },
  OPEN: { label: 'Open', variant: 'default' },
  CLOSED: { label: 'Closed', variant: 'outline' },
}

/** "2026-10-12T09:00" for <input type="datetime-local">, in the browser's time zone. */
export function toLocalInput(date: Date) {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

export const fromLocalInput = (value: string) => new Date(value).toISOString()
