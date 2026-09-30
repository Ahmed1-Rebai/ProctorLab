import { useState, type FormEvent } from 'react'
import type { ExamRequest, SecurityLevel } from '@/api/queries'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { SECURITY_LEVELS } from '@/components/format'
import { Button } from '@proctorlab/ui/components/button'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@proctorlab/ui/components/select'
import { Textarea } from '@proctorlab/ui/components/textarea'

const EMPTY: ExamRequest = { title: '', description: '', durationMinutes: 60, securityLevel: 'BROWSER' }

type Props = {
  initial?: ExamRequest
  submitLabel: string
  pending: boolean
  error: unknown
  onSubmit: (exam: ExamRequest) => void
  onCancel: () => void
}

export function ExamForm({ initial = EMPTY, submitLabel, pending, error, onSubmit, onCancel }: Props) {
  const [exam, setExam] = useState<ExamRequest>(initial)
  const set = <K extends keyof ExamRequest>(key: K, value: ExamRequest[K]) => setExam((e) => ({ ...e, [key]: value }))

  function submit(event: FormEvent) {
    event.preventDefault()
    onSubmit({ ...exam, title: exam.title.trim(), description: exam.description?.trim() ?? '' })
  }

  return (
    <form onSubmit={submit} className="space-y-5">
      <div className="space-y-2">
        <Label htmlFor="exam-title">Title</Label>
        <Input id="exam-title" value={exam.title} onChange={(e) => set('title', e.target.value)}
          placeholder="Java basics: midterm" maxLength={200} required autoFocus />
      </div>
      <div className="space-y-2">
        <Label htmlFor="exam-description">Instructions for candidates</Label>
        <Textarea id="exam-description" value={exam.description ?? ''} onChange={(e) => set('description', e.target.value)}
          placeholder="Allowed material, how answers are marked…" rows={3} maxLength={5000} />
      </div>
      <div className="grid gap-5 sm:grid-cols-2">
        <div className="space-y-2">
          <Label htmlFor="exam-duration">Duration (minutes)</Label>
          <Input id="exam-duration" type="number" min={1} max={600} value={exam.durationMinutes}
            onChange={(e) => set('durationMinutes', Number(e.target.value))} required />
        </div>
        <div className="space-y-2">
          <Label htmlFor="exam-security">Security level</Label>
          <Select value={exam.securityLevel} onValueChange={(value) => set('securityLevel', value as SecurityLevel)}>
            <SelectTrigger id="exam-security" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(SECURITY_LEVELS).map(([value, { label }]) => (
                <SelectItem key={value} value={value}>{label}</SelectItem>
              ))}
            </SelectContent>
          </Select>
          <p className="text-xs text-muted-foreground">{SECURITY_LEVELS[exam.securityLevel].hint}</p>
        </div>
      </div>
      <ProblemMessage error={error} />
      <div className="flex gap-2">
        <Button type="submit" disabled={pending}>{pending ? 'Saving…' : submitLabel}</Button>
        <Button type="button" variant="outline" onClick={onCancel}>Cancel</Button>
      </div>
    </form>
  )
}
