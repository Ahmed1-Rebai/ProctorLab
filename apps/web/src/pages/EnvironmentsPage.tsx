import { Button } from '@proctorlab/ui/components/button'
import { EmptyState } from '@proctorlab/ui/components/EmptyState'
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
import { timeAgo } from '@/components/format'
import { PageHeader } from '@/components/PageHeader'

/** The institution's coding environments: a template, the teacher's files, and the images built from them. */
export function EnvironmentsPage() {
  const { data: environments, error, isPending } = useEnvironments()
  const templates = useTemplates()
  const label = (template: Template) => templates.data?.find((t) => t.template === template)?.label ?? template
  return (
    <div className="space-y-8">
      <PageHeader title="Environments"
        description="The coding environment candidates get: VS Code in the browser, with the tools and libraries you choose, and no internet."
        actions={<NewEnvironment />} />
      {isPending && <Skeleton className="h-32 w-full rounded-xl" />}
      {error && <ProblemMessage error={error} />}
      {environments?.length === 0 && (
        <EmptyState icon={BoxIcon} title="No environment yet" action={<NewEnvironment />}>
          Create one from a template, add your project's files, then build it. A coding task then opens it for each candidate.
        </EmptyState>
      )}
      {environments && environments.length > 0 && (
        <ul className="sheet divide-y overflow-hidden">
          {environments.map((environment) => (
            <li key={environment.id}>
              <Link to={`/environments/${environment.id}`} className="flex flex-wrap items-center gap-x-6 gap-y-2 px-5 py-4 transition-colors hover:bg-accent/50">
                <BoxIcon className="size-5 shrink-0 text-muted-foreground" aria-hidden />
                <span className="min-w-40 flex-1">
                  <span className="block truncate font-medium">{environment.name}</span>
                  <span className="block text-sm text-muted-foreground">{label(environment.template)}</span>
                </span>
                <span className="hidden text-sm text-muted-foreground sm:block">edited {timeAgo(environment.updatedAt)}</span>
                <BuildStatus build={environment.latestBuild} />
              </Link>
            </li>
          ))}
        </ul>
      )}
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
