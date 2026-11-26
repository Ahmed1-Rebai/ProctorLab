import type { ReactNode } from 'react'
import { cn } from '../lib/utils'

type Tone = 'default' | 'success' | 'warning' | 'destructive' | 'primary'

const TONES: Record<Tone, string> = {
  default: '',
  success: 'text-success',
  warning: 'text-warning',
  destructive: 'text-destructive',
  primary: 'text-primary',
}

type Props = {
  label: ReactNode
  value: ReactNode
  /** One more fact under the figure: "of 30", "since October". */
  hint?: ReactNode
  /** The figure's colour says something only when it should be acted on. */
  tone?: Tone
  className?: string
}

/** One figure and its name. Several sit side by side in a <StatRow>. */
export function Stat({ label, value, hint, tone = 'default', className }: Props) {
  return (
    <div data-slot="stat" className={cn('min-w-0 space-y-1', className)}>
      <dt className="type-label truncate">{label}</dt>
      <dd className={cn('type-figure', TONES[tone])}>{value}</dd>
      {hint && <dd className="truncate text-xs text-muted-foreground">{hint}</dd>}
    </div>
  )
}

/** Figures in a row on one sheet, separated by hairlines; they wrap two by two on a phone. */
export function StatRow({ children, className }: { children: ReactNode; className?: string }) {
  return (
    <dl
      data-slot="stat-row"
      className={cn(
        'sheet grid grid-cols-2 gap-px overflow-hidden bg-border *:bg-card *:px-5 *:py-4 sm:grid-flow-col sm:auto-cols-fr sm:grid-cols-none',
        className,
      )}
    >
      {children}
    </dl>
  )
}
