import type { ReactNode } from 'react'
import { cn } from '../lib/utils'

type Props = {
  title: ReactNode
  /** One sentence under the title. */
  description?: ReactNode
  /** What can be done to the section: a button or a link, on the right. */
  action?: ReactNode
  /** For aria-labelledby, when the page has several sections of the same kind. */
  id?: string
  children: ReactNode
  className?: string
}

/** A part of a page: its heading, what can be done to it, and its content. */
export function Section({ title, description, action, id, children, className }: Props) {
  return (
    <section aria-labelledby={id} className={cn('space-y-4', className)}>
      <div className="flex flex-wrap items-end justify-between gap-x-6 gap-y-3">
        <div className="min-w-0 space-y-1">
          <h2 id={id} className="type-heading">{title}</h2>
          {description && <p className="max-w-prose text-sm text-muted-foreground">{description}</p>}
        </div>
        {action && <div className="flex flex-wrap items-center gap-2">{action}</div>}
      </div>
      {children}
    </section>
  )
}
