import { diffLines } from 'diff'
import { useMemo, useState } from 'react'
import type { ReviewFile } from '@/api/queries'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { cn } from '@proctorlab/ui/lib/utils'

const CHANGE = {
  ADDED: { label: 'Added', variant: 'default' },
  MODIFIED: { label: 'Changed', variant: 'secondary' },
  DELETED: { label: 'Deleted', variant: 'outline' },
  UNCHANGED: { label: 'Same as the starter', variant: 'outline' },
} as const

/**
 * The candidate's final files next to the starter project: pick a file, then read what changed (lines
 * added and removed) or the file as it ended.
 */
export function CodeReview({ files }: { files: ReviewFile[] }) {
  const [selected, setSelected] = useState(files[0]?.path)
  const [view, setView] = useState<'changes' | 'file'>('changes')
  const file = files.find((f) => f.path === selected) ?? files[0]
  if (!file) return <p className="text-sm text-muted-foreground">No files.</p>

  return (
    <div className="grid gap-4 lg:grid-cols-[18rem_1fr]" data-testid="code-review">
      <ul className="space-y-1 text-sm" aria-label="Files">
        {files.map((f) => (
          <li key={f.path}>
            <button type="button" onClick={() => setSelected(f.path)} aria-current={f.path === file.path}
              className={cn('flex w-full items-center justify-between gap-2 rounded-md px-2 py-1.5 text-left hover:bg-accent', f.path === file.path && 'bg-accent')}>
              <span className="min-w-0 truncate font-mono text-xs">{f.path}</span>
              {f.change !== 'UNCHANGED' && <Badge variant={CHANGE[f.change].variant} className="shrink-0">{CHANGE[f.change].label}</Badge>}
            </button>
          </li>
        ))}
      </ul>
      <div className="min-w-0 space-y-2">
        <div className="flex flex-wrap items-center gap-2">
          <h3 className="mr-auto font-mono text-sm">{file.path}</h3>
          <Button size="sm" variant={view === 'changes' ? 'secondary' : 'ghost'} onClick={() => setView('changes')}>Changes</Button>
          <Button size="sm" variant={view === 'file' ? 'secondary' : 'ghost'} onClick={() => setView('file')}>Final file</Button>
        </div>
        {view === 'changes' ? <Changes file={file} /> : <Lines text={file.content} />}
      </div>
    </div>
  )
}

function Lines({ text }: { text: string }) {
  return (
    <pre className="max-h-[32rem] overflow-auto rounded-lg border bg-muted/30 p-3 font-mono text-xs" aria-label="File">
      {text === '' ? '(empty)' : text}
    </pre>
  )
}

function Changes({ file }: { file: ReviewFile }) {
  const parts = useMemo(() => diffLines(file.starter ?? '', file.content), [file.starter, file.content])
  if (file.change === 'UNCHANGED') {
    return <p className="rounded-lg border bg-muted/30 px-3 py-2 text-sm text-muted-foreground">This file is the same as in the starter project.</p>
  }
  return (
    <pre className="max-h-[32rem] overflow-auto rounded-lg border font-mono text-xs" aria-label="Changes" data-testid="diff">
      {parts.flatMap((part, i) => {
        const lines = part.value.replace(/\n$/, '').split('\n')
        const kind = part.added ? 'added' : part.removed ? 'removed' : 'same'
        return lines.map((line, j) => (
          <div key={`${i}-${j}`} data-diff={kind}
            className={cn('px-3 whitespace-pre', kind === 'added' && 'bg-success/15', kind === 'removed' && 'bg-destructive/15 text-destructive')}>
            <span className="mr-2 inline-block w-3 select-none text-muted-foreground">{kind === 'added' ? '+' : kind === 'removed' ? '−' : ' '}</span>{line}
          </div>
        ))
      })}
    </pre>
  )
}
