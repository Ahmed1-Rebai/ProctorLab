import type { ReactNode } from 'react'
import { useTheme } from '@proctorlab/ui/lib/color-scheme'
import { cn } from '@proctorlab/ui/lib/utils'

/** The real screenshots, taken from the running app (.claude/skills/proctorlab-ui/scripts/welcome-snapshots.mjs). */
const SNAPSHOTS = {
  exam: { width: 2160, height: 1350 },
  editor: { width: 2160, height: 1350 },
  results: { width: 2160, height: 1350 },
  score: { width: 1140, height: 930 },
  checkin: { width: 780, height: 1560 },
} as const

export type SnapshotName = keyof typeof SNAPSHOTS

/** A screenshot of the product, in the version that matches the page's theme. */
export function Snapshot({ name, alt, eager = false, className }: { name: SnapshotName; alt: string; eager?: boolean; className?: string }) {
  const { dark } = useTheme()
  const { width, height } = SNAPSHOTS[name]
  return (
    <img src={`/welcome/${name}-${dark ? 'dark' : 'light'}.webp`} alt={alt} width={width} height={height}
      loading={eager ? 'eager' : 'lazy'} decoding="async" fetchPriority={eager ? 'high' : 'auto'}
      className={cn('block h-auto w-full select-none', className)} draggable={false} />
  )
}

/** A browser window around a screen: the frame says "this is the app", the title says which page. */
export function BrowserFrame({ title, children, className }: { title: string; children: ReactNode; className?: string }) {
  return (
    <div className={cn('overflow-hidden rounded-xl bg-card text-card-foreground shadow-raised ring-1 ring-black/5 dark:ring-white/10', className)}>
      <div className="flex h-8 items-center gap-3 border-b bg-muted/70 px-3">
        <span aria-hidden className="flex gap-1.5">
          <span className="size-2.5 rounded-full bg-foreground/15" />
          <span className="size-2.5 rounded-full bg-foreground/15" />
          <span className="size-2.5 rounded-full bg-foreground/15" />
        </span>
        <span className="mx-auto max-w-[60%] truncate rounded-md bg-card/80 px-3 py-0.5 text-center text-[0.6875rem] text-muted-foreground">{title}</span>
        <span aria-hidden className="w-[2.625rem]" />
      </div>
      {children}
    </div>
  )
}

/** A phone around a screen: the candidate's own phone during the check-in. */
export function PhoneFrame({ children, className }: { children: ReactNode; className?: string }) {
  return (
    <div className={cn('rounded-[2.25rem] bg-[oklch(0.2_0.04_266)] p-2.5 shadow-raised ring-1 ring-white/10', className)}>
      <div className="relative overflow-hidden rounded-[1.75rem] bg-background">
        <span aria-hidden className="absolute top-2 left-1/2 z-10 h-5 w-20 -translate-x-1/2 rounded-full bg-[oklch(0.2_0.04_266)]" />
        {children}
      </div>
    </div>
  )
}
