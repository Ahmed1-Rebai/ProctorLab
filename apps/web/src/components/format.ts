import type { SecurityLevel } from '@/api/queries'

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
