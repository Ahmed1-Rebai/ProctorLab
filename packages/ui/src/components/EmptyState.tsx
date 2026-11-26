import type { LucideIcon } from 'lucide-react'
import type { ReactNode } from 'react'
import { cn } from '../lib/utils'

type Props = {
  /** What is missing, in a few words: "No exams yet". */
  title: ReactNode
  /** What to do next, in one sentence. */
  children?: ReactNode
  icon?: LucideIcon
  /** The button that fills the place. */
  action?: ReactNode
  /** A line inside a section rather than a whole page: less room, no icon. */
  compact?: boolean
  className?: string
}

/** An empty place says what belongs here and how to put it there. */
export function EmptyState({ title, children, icon: Icon, action, compact = false, className }: Props) {
  return (
    <div
      data-slot="empty-state"
      className={cn(
        'flex flex-col items-center rounded-xl border border-dashed border-input/80 text-center',
        compact ? 'gap-1 px-5 py-7' : 'gap-3 px-6 py-14',
        className,
      )}
    >
      {Icon && !compact && (
        <span className="grid size-11 place-items-center rounded-full bg-accent text-primary">
          <Icon className="size-5" aria-hidden />
        </span>
      )}
      <div className="max-w-md space-y-1">
        <p className={cn('font-medium', compact && 'text-sm')}>{title}</p>
        {children && <p className="text-sm text-muted-foreground">{children}</p>}
      </div>
      {action && <div className={compact ? 'mt-2' : 'mt-1'}>{action}</div>}
    </div>
  )
}
