import { Button } from '@proctorlab/ui/components/button'
import { Card, CardContent } from '@proctorlab/ui/components/card'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle, DialogTrigger } from '@proctorlab/ui/components/dialog'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@proctorlab/ui/components/select'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { BoxIcon, PlusIcon } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { useEnvironmentMutations, useEnvironments, useTemplates, type Template } from '@/api/queries'
import { BuildStatus } from '@/components/environment/BuildStatus'
import { formatDateTime } from '@/components/format'

/** The institution's coding environments: a template, the teacher's files, and the images built from them. */
export function EnvironmentsPage() {
  const { data: environments, error, isPending } = useEnvironments()
  const templates = useTemplates()
  const label = (template: Template) => templates.data?.find((t) => t.template === template)?.label ?? template
  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div className="space-y-1">
          <h1 className="text-2xl font-semibold tracking-tight">Environments</h1>
          <p className="text-sm text-muted-foreground">
            The coding environment candidates get: VS Code in the browser, with the tools and libraries you choose, and no internet.
          </p>
        </div>
        <NewEnvironment />
      </header>
      {isPending && <Skeleton className="h-32 w-full" />}
      {error && <ProblemMessage error={error} />}
      {environments?.length === 0 && (
        <p className="rounded-xl border border-dashed p-8 text-center text-sm text-muted-foreground">No environment yet. Create one from a template.</p>
      )}
      <ul className="grid gap-3 md:grid-cols-2">
        {environments?.map((environment) => (
          <li key={environment.id}>
            <Link to={`/environments/${environment.id}`} className="block">
              <Card className="transition-colors hover:bg-accent">
                <CardContent className="flex items-start gap-3">
                  <BoxIcon className="mt-0.5 size-5 shrink-0 text-primary" />
                  <div className="min-w-0 flex-1 space-y-1">
                    <p className="truncate font-medium">{environment.name}</p>
                    <p className="text-xs text-muted-foreground">{label(environment.template)} · edited {formatDateTime(environment.updatedAt)}</p>
                  </div>
                  <BuildStatus build={environment.latestBuild} />
                </CardContent>
              </Card>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  )
}

function NewEnvironment() {
  const templates = useTemplates()
  const { create } = useEnvironmentMutations()
  const navigate = useNavigate()
  const [name, setName] = useState('')
  const [template, setTemplate] = useState<Template>('JAVA_MAVEN')

  function submit(event: FormEvent) {
    event.preventDefault()
    create.mutate({ name: name.trim(), template, files: {} }, { onSuccess: (created) => navigate(`/environments/${created.id}`) })
  }

  return (
    <Dialog onOpenChange={() => create.reset()}>
      <DialogTrigger asChild><Button><PlusIcon /> New environment</Button></DialogTrigger>
      <DialogContent>
        <form onSubmit={submit} className="space-y-5">
          <DialogHeader>
            <DialogTitle>New environment</DialogTitle>
            <DialogDescription>Start from a template; you can then change its project file and build the image.</DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="environment-name">Name</Label>
            <Input id="environment-name" value={name} onChange={(e) => setName(e.target.value)} maxLength={200} placeholder="e.g. Spring Boot REST API" required />
          </div>
          <div className="space-y-2">
            <Label htmlFor="environment-template">Template</Label>
            <Select value={template} onValueChange={(value) => setTemplate(value as Template)}>
              <SelectTrigger id="environment-template" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                {templates.data?.map((t) => <SelectItem key={t.template} value={t.template}>{t.label}</SelectItem>)}
              </SelectContent>
            </Select>
            <p className="text-xs text-muted-foreground">{templates.data?.find((t) => t.template === template)?.description}</p>
          </div>
          <ProblemMessage error={create.error} />
          <DialogFooter><Button type="submit" disabled={create.isPending || name.trim() === ''}>Create</Button></DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
