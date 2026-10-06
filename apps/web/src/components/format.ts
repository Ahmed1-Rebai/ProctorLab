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

/** What each proctoring event means, for proctors. */
export const EVENT_LABELS: Record<string, string> = {
  DISPLAY_ADDED: 'Second screen',
  DISPLAY_REMOVED: 'Screen removed',
  PROHIBITED_PROCESS: 'Blocked program',
  PROHIBITED_PROCESS_CLOSED: 'Blocked program closed',
  FOCUS_LOST: 'Left the exam window',
  FOCUS_RETURNED: 'Back in the exam window',
  SHORTCUT_BLOCKED: 'Blocked shortcut',
  EXIT_ATTEMPT: 'Tried to close',
  FACE_MISSING: 'No face',
  FACE_RETURNED: 'Face back',
  MULTIPLE_FACES: 'Another person',
  PHONE_DETECTED: 'Phone',
  HEADPHONES_DETECTED: 'Headphones or earbuds',
  DEVICE_DETECTED: 'Another device (screen, remote, computer)',
  GAZE_AWAY: 'Looking away',
  CAMERA_UNAVAILABLE: 'Camera stopped',
  CAMERA_RESTORED: 'Camera back',
  HEARTBEAT_MISSED: 'Secure Client silent',
  HEARTBEAT_RESUMED: 'Secure Client back',
  SEQUENCE_GAP: 'Reports missing',
  CLIENT_RESTARTED: 'Secure Client restarted',
  WARNING_SENT: 'Warning sent',
  ATTEMPT_TERMINATED: 'Attempt ended',
}

/** "just now", "3 min ago", "2 h ago" */
export function timeAgo(iso: string, now = Date.now()) {
  const seconds = Math.max(0, Math.round((now - Date.parse(iso)) / 1000))
  if (seconds < 45) return 'just now'
  if (seconds < 3600) return `${Math.round(seconds / 60)} min ago`
  return `${Math.round(seconds / 3600)} h ago`
}
