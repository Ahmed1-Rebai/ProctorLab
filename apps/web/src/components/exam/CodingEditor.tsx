import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { useEnvironments, type Coding, type ItemRequest } from '@/api/queries'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { BuildStatus } from '@/components/environment/BuildStatus'
import { Button } from '@proctorlab/ui/components/button'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@proctorlab/ui/components/select'
import { Textarea } from '@proctorlab/ui/components/textarea'

type Props = {
  initial?: ItemRequest
  number: number
  pending: boolean
  error: unknown
  onSave: (item: ItemRequest) => void
  onCancel: () => void
}

/** Writes or edits the exam's coding task: what to do, and the environment candidates work in. */
export function CodingEditor({ initial, number, pending, error, onSave, onCancel }: Props) {
  const environments = useEnvironments()
  const start = initial?.content.type === 'CODING' ? initial.content : undefined
  const [points, setPoints] = useState(initial?.points ?? 10)
  const [prompt, setPrompt] = useState(start?.prompt ?? '')
  const [environmentId, setEnvironmentId] = useState(start?.environmentId ?? '')
  const ready = (environments.data ?? []).filter((environment) => environment.latestBuild?.status === 'SUCCEEDED')
  const chosen = (environments.data ?? []).find((environment) => environment.id === environmentId)

  function submit(event: FormEvent) {
    event.preventDefault()
    const content: Coding = { type: 'CODING', prompt: prompt.trim(), environmentId, image: null }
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

      <ProblemMessage error={error} />
      <div className="flex gap-2">
        <Button type="submit" disabled={pending || environmentId === '' || prompt.trim() === ''}>{pending ? 'Saving…' : 'Save coding task'}</Button>
        <Button type="button" variant="outline" onClick={onCancel}>Cancel</Button>
      </div>
    </form>
  )
}
