import { CheckCircle2Icon, CircleMinusIcon, CircleXIcon } from 'lucide-react'
import type { TestView } from '@/api/queries'
import { cn } from '@proctorlab/ui/lib/utils'

const STATUS = {
  PASSED: { label: 'Passed', icon: CheckCircle2Icon, tone: 'text-success' },
  FAILED: { label: 'Failed', icon: CircleXIcon, tone: 'text-destructive' },
  ERROR: { label: 'Error', icon: CircleXIcon, tone: 'text-destructive' },
  SKIPPED: { label: 'Skipped', icon: CircleMinusIcon, tone: 'text-muted-foreground' },
} as const

/** The hidden tests of a grading, each with its result and, when it did not pass, why. */
export function TestList({ tests }: { tests: TestView[] }) {
  // The ones to look at come first: failures, then errors, skipped and passed (each group in the tool's order).
  const rank = { FAILED: 0, ERROR: 0, SKIPPED: 1, PASSED: 2 } as const
  const sorted = [...tests].sort((a, b) => rank[a.status] - rank[b.status])
  return (
    <ul className="divide-y rounded-lg border text-sm" aria-label="Tests">
      {sorted.map((test, index) => {
        const { icon: Icon, tone, label } = STATUS[test.status]
        return (
          <li key={`${test.name}-${index}`} className="space-y-1 px-3 py-2" data-test-status={test.status}>
            <div className="flex items-center gap-2">
              <Icon className={cn('size-4 shrink-0', tone)} aria-label={label} />
              <span className="font-mono text-xs">{test.suite ? `${test.suite} · ` : ''}{test.name}</span>
              {test.seconds !== null && test.seconds !== undefined && (
                <span className="ml-auto text-xs text-muted-foreground tabular-nums">{test.seconds.toFixed(2)} s</span>
              )}
            </div>
            {test.message && <p className="pl-6 font-mono text-xs break-words whitespace-pre-wrap text-muted-foreground">{test.message}</p>}
          </li>
        )
      })}
    </ul>
  )
}
