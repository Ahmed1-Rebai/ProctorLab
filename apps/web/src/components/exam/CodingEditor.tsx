import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { useEnvironments, useTemplates, type Coding, type ItemRequest } from '@/api/queries'
import { FileSetEditor } from '@/components/exam/FileSetEditor'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { BuildStatus } from '@/components/environment/BuildStatus'
import { Button } from '@proctorlab/ui/components/button'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@proctorlab/ui/components/select'
import { Textarea } from '@proctorlab/ui/components/textarea'
import { QuestionImageField } from './QuestionImageField'

type Props = {
  examId: string
  initial?: ItemRequest
  number: number
  pending: boolean
  error: unknown
  onSave: (item: ItemRequest) => void
  onCancel: () => void
}

/** Writes or edits the exam's coding task: what to do, and the environment candidates work in. */
export function CodingEditor({ examId, initial, number, pending, error, onSave, onCancel }: Props) {
  const environments = useEnvironments()
  const templates = useTemplates()
  const start = initial?.content.type === 'CODING' ? initial.content : undefined
  const [points, setPoints] = useState(initial?.points ?? 10)
  const [prompt, setPrompt] = useState(start?.prompt ?? '')
  const [imageId, setImageId] = useState<string | null>(start?.imageId ?? null)
  const [environmentId, setEnvironmentId] = useState(start?.environmentId ?? '')
  const [hidden, setHidden] = useState<[string, string][]>(Object.entries(start?.hiddenTests ?? {}))
  const [solution, setSolution] = useState<[string, string][]>(Object.entries(start?.solution ?? {}))
  const ready = (environments.data ?? []).filter((environment) => environment.latestBuild?.status === 'SUCCEEDED')
  const chosen = (environments.data ?? []).find((environment) => environment.id === environmentId)

  const example = templates.data?.find((template) => template.template === chosen?.template)
  const paths = [...hidden, ...solution].map(([path]) => path)
  const duplicate = new Set(hidden.map(([path]) => path)).size !== hidden.length || new Set(solution.map(([path]) => path)).size !== solution.length
  const incomplete = hidden.length === 0 || paths.some((path) => path === '')

  function submit(event: FormEvent) {
    event.preventDefault()
    const content: Coding = {
      type: 'CODING', prompt: prompt.trim(), environmentId, image: null,
      hiddenTests: Object.fromEntries(hidden), solution: Object.fromEntries(solution), imageId,
    }
    onSave({ points, content })
  }

  return (
    <form onSubmit={submit} className="space-y-5 rounded-xl border bg-card p-5 shadow-xs">
      <div className="flex items-baseline justify-between gap-4">
        <h3 className="font-semibold">Coding task {number}</h3>
        <div className="flex items-center gap-2">
          <Label htmlFor={`points-${number}`} className="text-muted-foreground">Points</Label>
          <Input id={`points-${number}`} type="number" min={0} max={1000} step={0.5} className="w-24"
            value={points} onChange={(e) => setPoints(Number(e.target.value))} required />
        </div>
      </div>

      <div className="space-y-2">
        <Label htmlFor={`prompt-${number}`}>What candidates must do</Label>
        <Textarea id={`prompt-${number}`} value={prompt} rows={4} maxLength={4000} required autoFocus
          placeholder="Fix the Calculator class so that every test passes, then add a subtract method."
          onChange={(e) => setPrompt(e.target.value)} />
      </div>

      <QuestionImageField examId={examId} imageId={imageId} onChange={setImageId} />

      <div className="space-y-2">
        <Label htmlFor={`environment-${number}`}>Environment</Label>
        <Select value={environmentId} onValueChange={setEnvironmentId}>
          <SelectTrigger id={`environment-${number}`} className="w-full max-w-md" aria-label="Environment">
            <SelectValue placeholder={ready.length === 0 ? 'No environment is built yet' : 'Choose an environment'} />
          </SelectTrigger>
          <SelectContent>
            {ready.map((environment) => (
              <SelectItem key={environment.id} value={environment.id}>{environment.name}</SelectItem>
            ))}
            {/* Keep the current choice visible even when its latest build is not ready any more. */}
            {chosen && !ready.some((environment) => environment.id === chosen.id) && (
              <SelectItem value={chosen.id}>{chosen.name}</SelectItem>
            )}
          </SelectContent>
        </Select>
        <p className="text-sm text-muted-foreground">
          Each candidate gets their own VS Code in this environment, without internet access. Only environments with a successful
          build can be used. <Link to="/environments" className="underline underline-offset-2">Manage environments</Link>
        </p>
        {chosen && <BuildStatus build={chosen.latestBuild} />}
      </div>

      <fieldset className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <legend className="text-sm font-medium">Hidden tests</legend>
          {example && (
            <Button type="button" variant="outline" size="sm"
              onClick={() => { setHidden(Object.entries(example.exampleHiddenTests)); setSolution(Object.entries(example.exampleSolution)) }}>
              Use the example
            </Button>
          )}
        </div>
        <p className="text-sm text-muted-foreground">
          Files copied into the project when the exam is over; they run against each candidate's work and never leave the server.
          The share of tests that pass is the share of the points. Candidates cannot see or change them.
        </p>
        <FileSetEditor label="Hidden test" files={hidden} placeholderPath="src/test/java/exam/HiddenTest.java" onChange={setHidden} />
      </fieldset>

      <fieldset className="space-y-3">
        <legend className="text-sm font-medium">Reference solution</legend>
        <p className="text-sm text-muted-foreground">
          Your own solution. Before a session can be scheduled, the hidden tests must all pass against it (you run that check on the question).
        </p>
        <FileSetEditor label="Solution file" files={solution} placeholderPath="src/main/java/exam/Calculator.java" onChange={setSolution} />
      </fieldset>

      {duplicate && <p className="text-sm text-destructive">Two files have the same path.</p>}
      <ProblemMessage error={error} />
      <div className="flex gap-2">
        <Button type="submit" disabled={pending || environmentId === '' || prompt.trim() === '' || incomplete || duplicate}>{pending ? 'Saving…' : 'Save coding task'}</Button>
        <Button type="button" variant="outline" onClick={onCancel}>Cancel</Button>
      </div>
    </form>
  )
}
