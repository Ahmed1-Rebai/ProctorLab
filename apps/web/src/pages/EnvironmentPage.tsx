import { Button } from '@proctorlab/ui/components/button'
import { Trail } from '@/app/trail'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@proctorlab/ui/components/card'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { Textarea } from '@proctorlab/ui/components/textarea'
import { cn } from '@proctorlab/ui/lib/utils'
import { ChevronLeftIcon, HammerIcon, RotateCcwIcon, SaveIcon, Trash2Icon } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { useBuild, useEnvironment, useEnvironmentMutations, useTemplates, type EnvironmentDetails, type TemplateView } from '@/api/queries'
import { ConfirmDelete } from '@/components/exam/ConfirmDelete'
import { BuildStatus } from '@/components/environment/BuildStatus'
import { formatDateTime } from '@/components/format'

/** One environment: its editable files, its builds, and the log of the selected build. */
export function EnvironmentPage() {
  const { environmentId = '' } = useParams()
  const environment = useEnvironment(environmentId)
  const templates = useTemplates()
  if (environment.isPending || templates.isPending) return <Skeleton className="h-96 w-full" />
  if (environment.error) return <ProblemMessage error={environment.error} />
  if (templates.error) return <ProblemMessage error={templates.error} />
  const template = templates.data.find((t) => t.template === environment.data.template)!
  return <Editor key={environment.data.id} environment={environment.data} template={template} />
}

function Editor({ environment, template }: { environment: EnvironmentDetails; template: TemplateView }) {
  const navigate = useNavigate()
  const { update, build, remove } = useEnvironmentMutations(environment.id)
  const [name, setName] = useState(environment.name)
  // Each editable file: the teacher's version, or the template's.
  const [files, setFiles] = useState<Record<string, string>>(() =>
    Object.fromEntries(Object.entries(template.editableFiles).map(([file, starter]) => [file, environment.files[file] ?? starter])))
  const [selected, setSelected] = useState<string | undefined>(environment.builds[0]?.id)
  const latest = environment.builds[0]
  const building = latest?.status === 'QUEUED' || latest?.status === 'RUNNING'

  // Only files that differ from the template are stored.
  const changed = Object.fromEntries(Object.entries(files).filter(([file, content]) => content !== template.editableFiles[file]))
  const dirty = name.trim() !== environment.name || JSON.stringify(changed) !== JSON.stringify(environment.files)

  function save(then?: () => void) {
    update.mutate({ name: name.trim(), template: environment.template, files: changed }, {
      onSuccess: () => { toast.success('Saved'); then?.() },
      onError: (e) => toast.error(e.message),
    })
  }

  function startBuild() {
    const go = () => build.mutate(undefined, {
      onSuccess: (queued) => { setSelected(queued.id); toast.success(`Build #${queued.number} queued`) },
      onError: (e) => toast.error(e.message),
    })
    if (dirty) save(go)
    else go()
  }

  return (
    <div className="space-y-6">
      <Trail above={[{ to: '/environments', label: 'Environments' }]} current={environment.name} />
      <Link to="/environments" className="-ml-1 inline-flex items-center gap-0.5 text-sm text-muted-foreground transition-colors hover:text-foreground lg:hidden">
        <ChevronLeftIcon className="size-4" /> Environments
      </Link>
      <header className="flex flex-wrap items-start justify-between gap-4">
        <div className="min-w-64 flex-1 space-y-2">
          <Label htmlFor="environment-name" className="sr-only">Name</Label>
          <Input id="environment-name" value={name} onChange={(e) => setName(e.target.value)} maxLength={200}
            className="h-12 border-transparent bg-transparent px-2 text-[1.5rem] font-semibold tracking-[-0.02em] shadow-none hover:border-input focus-visible:border-input md:text-[1.5rem]" />
          <p className="text-sm text-muted-foreground">{template.label}: {template.description}</p>
        </div>
        <div className="flex gap-2">
          <Button variant="outline" disabled={!dirty || update.isPending} onClick={() => save()}><SaveIcon /> Save</Button>
          <Button disabled={building || build.isPending || update.isPending} onClick={startBuild}><HammerIcon /> {dirty ? 'Save and build' : 'Build'}</Button>
          <ConfirmDelete title={`Delete “${environment.name}”?`} description="Its images stay in the registry, but it can no longer be built."
            onConfirm={() => remove.mutate(undefined, { onSuccess: () => navigate('/environments') })}>
            <Button variant="outline" size="icon" className="text-destructive" aria-label="Delete"><Trash2Icon /></Button>
          </ConfirmDelete>
        </div>
      </header>

      {Object.keys(files).length > 0 && (
        <div className="grid gap-4">
          {Object.entries(files).map(([file, content]) => (
            <Card key={file}>
              <CardHeader className="flex flex-row items-center justify-between">
                <div>
                  <CardTitle className="font-mono text-sm">{file}</CardTitle>
                  <CardDescription>{content === template.editableFiles[file] ? 'As in the template.' : 'Changed: used instead of the template’s.'}</CardDescription>
                </div>
                <Button variant="ghost" size="sm" disabled={content === template.editableFiles[file]}
                  onClick={() => setFiles((all) => ({ ...all, [file]: template.editableFiles[file] }))}><RotateCcwIcon /> Template’s version</Button>
              </CardHeader>
              <CardContent>
                <Textarea value={content} onChange={(e) => setFiles((all) => ({ ...all, [file]: e.target.value }))} spellCheck={false}
                  aria-label={file} className="min-h-72 font-mono text-xs" />
              </CardContent>
            </Card>
          ))}
        </div>
      )}

      <section className="grid gap-4 lg:grid-cols-[260px_1fr]">
        <div className="space-y-2">
          <h2 className="type-heading">Builds</h2>
          {environment.builds.length === 0 && <p className="text-sm text-muted-foreground">Build the image to use it in an exam.</p>}
          <ul className="space-y-2">
            {environment.builds.map((b) => (
              <li key={b.id}>
                <button type="button" onClick={() => setSelected(b.id)} data-build={b.number}
                  className={cn('flex w-full items-center justify-between gap-2 rounded-lg bg-card px-3 py-2.5 text-left text-sm shadow-sheet transition-colors hover:bg-accent/60', selected === b.id && 'bg-accent ring-1 ring-primary')}>
                  <span>#{b.number} <span className="text-xs text-muted-foreground">{formatDateTime(b.requestedAt)}</span></span>
                  <BuildStatus build={b} />
                </button>
              </li>
            ))}
          </ul>
        </div>
        {selected && <BuildLog environmentId={environment.id} buildId={selected}
          listStatus={environment.builds.find((b) => b.id === selected)?.status} />}
      </section>
    </div>
  )
}

function BuildLog({ environmentId, buildId, listStatus }: { environmentId: string; buildId: string; listStatus: string | undefined }) {
  const { data, error, refetch } = useBuild(environmentId, buildId)
  const end = useRef<HTMLDivElement>(null)
  // The list noticed a new status first: show the log that goes with it at once.
  useEffect(() => { void refetch() }, [listStatus, refetch])
  useEffect(() => { end.current?.scrollIntoView({ block: 'nearest' }) }, [data?.log])
  if (error) return <ProblemMessage error={error} />
  if (!data) return <Skeleton className="h-64 w-full" />
  const { build } = data
  return (
    <div className="min-w-0 space-y-2" data-build-log={build.status}>
      <div className="flex flex-wrap items-center gap-2">
        <h2 className="type-heading">Build #{build.number}</h2>
        <BuildStatus build={build} />
      </div>
      {build.status === 'SUCCEEDED' && (
        <div className="sheet space-y-1 p-4 text-sm">
          <p className="break-all font-mono text-xs" data-image>{build.image}</p>
          <ul className="list-disc pl-5 text-muted-foreground">{build.checks.map((check) => <li key={check}>✓ {check}</li>)}</ul>
        </div>
      )}
      {build.error && <p className="rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm text-destructive">{build.error}</p>}
      <pre className="max-h-[32rem] overflow-auto rounded-lg border bg-muted/40 p-3 font-mono text-xs leading-relaxed whitespace-pre-wrap" aria-label="Build log">
        {data.log || 'Waiting for the runner…'}
        <div ref={end} />
      </pre>
    </div>
  )
}
