import type { ReactNode } from 'react'
import { formatPoints } from '@proctorlab/ui/lib/format'
import { cn } from '@proctorlab/ui/lib/utils'

type Props = {
  number: number
  prompt: ReactNode
  points: number
  /** Buttons after the marks (the teacher's Edit and Delete). */
  actions?: ReactNode
  children?: ReactNode
  className?: string
}

/**
 * A question laid out as on an exam paper: its number hangs in the left margin, its marks sit in the right one, and
 * everything that belongs to it (picture, options, editor) lines up under the prompt. The same sheet shows the
 * question to the teacher who writes it and to the candidate who answers it.
 */
export function QuestionSheet({ number, prompt, points, actions, children, className }: Props) {
  return (
    <div data-slot="question-sheet" className={cn('sheet p-5 sm:p-6', className)}>
      <div className="grid grid-cols-[1.5rem_minmax(0,1fr)] gap-x-3 gap-y-4 sm:grid-cols-[1.75rem_minmax(0,1fr)] sm:gap-x-4">
        <span aria-hidden className="text-right text-lg leading-7 font-semibold text-muted-foreground tabular-nums">{number}</span>
        <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-2">
          <p className="min-w-0 flex-1 basis-64 text-[1.0625rem] leading-7 font-medium whitespace-pre-line">{prompt}</p>
          <div className="flex shrink-0 items-center gap-1">
            <span className="px-1 text-sm leading-7 font-medium text-muted-foreground tabular-nums">{formatPoints(points)}</span>
            {actions}
          </div>
        </div>
        {children && <div className="col-start-2 min-w-0 space-y-4">{children}</div>}
      </div>
    </div>
  )
}
