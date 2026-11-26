import type { ReactNode } from 'react'
import { cn } from '../lib/utils'

type Option<T extends string> = { value: T; label: ReactNode; count?: number }

type Props<T extends string> = {
  /** What the choice is about, for screen readers: "Which exams". */
  label: string
  value: T
  onChange: (value: T) => void
  options: Option<T>[]
  className?: string
}

/** A choice between a few views of the same list: one is always selected. Arrow keys move between them. */
export function Segmented<T extends string>({ label, value, onChange, options, className }: Props<T>) {
  function onKeyDown(event: React.KeyboardEvent<HTMLDivElement>) {
    if (event.key !== 'ArrowRight' && event.key !== 'ArrowLeft') return
    event.preventDefault()
    const index = options.findIndex((option) => option.value === value)
    const next = options[(index + (event.key === 'ArrowRight' ? 1 : options.length - 1)) % options.length]
    onChange(next.value)
    const buttons = event.currentTarget.querySelectorAll<HTMLButtonElement>('[role=tab]')
    buttons[options.indexOf(next)]?.focus()
  }

  return (
    <div role="tablist" aria-label={label} onKeyDown={onKeyDown}
      className={cn('inline-flex max-w-full gap-0.5 overflow-x-auto rounded-lg bg-muted p-0.5', className)}>
      {options.map((option) => {
        const selected = option.value === value
        return (
          <button
            key={option.value}
            type="button"
            role="tab"
            aria-selected={selected}
            tabIndex={selected ? 0 : -1}
            onClick={() => onChange(option.value)}
            className={cn(
              'inline-flex h-8 shrink-0 items-center gap-1.5 rounded-md px-3 text-sm font-medium whitespace-nowrap transition-colors',
              selected ? 'bg-card text-foreground shadow-sheet' : 'text-muted-foreground hover:text-foreground',
            )}
          >
            {option.label}
            {option.count !== undefined && (
              <span className={cn('tabular-nums', selected ? 'text-muted-foreground' : 'opacity-80')}>{option.count}</span>
            )}
          </button>
        )
      })}
    </div>
  )
}
