import type { SecurityLevel, SessionStatus } from '@/api/queries'

export const SECURITY_LEVELS: Record<SecurityLevel, { label: string; hint: string }> = {
  BROWSER: { label: 'Browser', hint: 'Tab, focus and camera checks in the web browser. For quizzes.' },
  SECURE_CLIENT: {
    label: 'Secure Client',
    hint: 'Desktop app with display, app and virtual-machine checks. For coding and final exams.',
  },
}

const dateTime = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' })

export const formatDateTime = (iso: string) => dateTime.format(new Date(iso))

export const formatPoints = (points: number) => `${Number(points.toFixed(2))} ${points === 1 ? 'pt' : 'pts'}`

export function formatDuration(minutes: number) {
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  return h ? `${h} h${m ? ` ${m} min` : ''}` : `${m} min`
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

/** 01:04:09 or 04:09 */
export function formatCountdown(ms: number) {
  const total = Math.max(0, Math.ceil(ms / 1000))
  const h = Math.floor(total / 3600)
  const m = Math.floor((total % 3600) / 60)
  const s = total % 60
  const pad = (n: number) => String(n).padStart(2, '0')
  return h ? `${pad(h)}:${pad(m)}:${pad(s)}` : `${pad(m)}:${pad(s)}`
}

/** "1 candidate", "3 candidates" */
export const plural = (count: number, word: string) => `${count} ${word}${count === 1 ? '' : 's'}`
