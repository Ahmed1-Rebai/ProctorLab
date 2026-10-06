import { useState, type FormEvent } from 'react'
import type { CheckInPolicy, ExamRequest, ResultPolicy, SecurityLevel } from '@/api/queries'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { SECURITY_LEVELS } from '@/components/format'
import { Button } from '@proctorlab/ui/components/button'
import { Checkbox } from '@proctorlab/ui/components/checkbox'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'
import { RadioGroup, RadioGroupItem } from '@proctorlab/ui/components/radio-group'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@proctorlab/ui/components/select'
import { Textarea } from '@proctorlab/ui/components/textarea'

/** A new exam: a proctor approves each check-in, and the room is photographed (as the API does by default). */
const DEFAULT_CHECK_IN: CheckInPolicy = { approval: 'PROCTOR', roomScan: true }
const EMPTY: ExamRequest = {
  title: '', description: '', durationMinutes: 60, securityLevel: 'BROWSER', checkIn: DEFAULT_CHECK_IN,
  result: { passingScore: null, certificate: false },
}

const APPROVALS: { value: CheckInPolicy['approval']; label: string; hint: string }[] = [
  { value: 'PROCTOR', label: 'A proctor approves every check-in', hint: 'The exam starts when a proctor has looked at the photos and the checks.' },
  {
    value: 'AUTOMATIC',
    label: 'Start the exam by itself when every check passes',
    hint: 'Faces matched, nothing found in the room. Anything failed or uncertain still goes to a proctor.',
  },
]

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
      <ResultFields value={exam.result ?? { passingScore: null, certificate: false }} onChange={(result) => set('result', result)} />
      {exam.securityLevel === 'SECURE_CLIENT' && (
        <CheckInFields value={exam.checkIn ?? DEFAULT_CHECK_IN} onChange={(checkIn) => set('checkIn', checkIn)} />
      )}
      <ProblemMessage error={error} />
      <div className="flex gap-2">
        <Button type="submit" disabled={pending}>{pending ? 'Saving…' : submitLabel}</Button>
        <Button type="button" variant="outline" onClick={onCancel}>Cancel</Button>
      </div>
    </form>
  )
}

/** How a Secure Client exam's check-in ends, and whether the candidate photographs the room with their phone. */
function CheckInFields({ value, onChange }: { value: CheckInPolicy; onChange: (value: CheckInPolicy) => void }) {
  return (
    <fieldset className="space-y-4 rounded-xl border p-4">
      <legend className="px-1 text-sm font-medium">Check-in</legend>
      <p className="text-sm text-muted-foreground">
        Candidates check in with their phone: a live selfie and an identity document, compared automatically, then their face
        at the computer.
      </p>
      <RadioGroup value={value.approval} onValueChange={(approval) => onChange({ ...value, approval: approval as CheckInPolicy['approval'] })}
        aria-label="When the exam starts">
        {APPROVALS.map((option) => (
          <Label key={option.value} htmlFor={`approval-${option.value}`}
            className="flex items-start gap-3 rounded-lg border p-3 font-normal has-data-checked:border-primary has-data-checked:bg-primary/5">
            <RadioGroupItem id={`approval-${option.value}`} value={option.value} className="mt-0.5" />
            <span className="space-y-0.5">
              <span className="block font-medium">{option.label}</span>
              <span className="block text-xs text-muted-foreground">{option.hint}</span>
            </span>
          </Label>
        ))}
      </RadioGroup>
      <Label htmlFor="room-scan" className="flex items-start gap-3 font-normal">
        <Checkbox id="room-scan" checked={value.roomScan} onCheckedChange={(checked) => onChange({ ...value, roomScan: checked === true })}
          className="mt-0.5" />
        <span className="space-y-0.5">
          <span className="block font-medium">Photograph the room</span>
          <span className="block text-xs text-muted-foreground">
            The four walls and the desk, checked for people, phones, other screens and notes.
          </span>
        </span>
      </Label>
    </fieldset>
  )
}

/** The pass mark, and whether candidates who reach it receive a certificate. */
function ResultFields({ value, onChange }: { value: ResultPolicy; onChange: (value: ResultPolicy) => void }) {
  return (
    <fieldset className="space-y-4 rounded-xl border p-4">
      <legend className="px-1 text-sm font-medium">Passing score and certificate</legend>
      <div className="flex flex-wrap items-end gap-4">
        <div className="space-y-2">
          <Label htmlFor="passing-score">Passing score</Label>
          <div className="flex items-center gap-2">
            <Input id="passing-score" type="number" min={1} max={100} className="w-24" placeholder="None"
              value={value.passingScore ?? ''} aria-describedby="passing-score-hint"
              onChange={(e) => {
                const score = e.target.value === '' ? null : Math.min(100, Math.max(1, Math.round(Number(e.target.value))))
                onChange({ passingScore: score, certificate: score === null ? false : value.certificate })
              }} />
            <span className="text-sm text-muted-foreground">% of the points</span>
          </div>
        </div>
        <Label htmlFor="certificate" className="flex items-start gap-3 pb-2 font-normal">
          <Checkbox id="certificate" checked={value.certificate} disabled={value.passingScore == null}
            onCheckedChange={(checked) => onChange({ ...value, certificate: checked === true })} className="mt-0.5" />
          <span className="space-y-0.5">
            <span className="block font-medium">Give a certificate to candidates who pass</span>
            <span className="block text-xs text-muted-foreground">A PDF with their name and score, and a link anyone can use to check it.</span>
          </span>
        </Label>
      </div>
      <p id="passing-score-hint" className="text-xs text-muted-foreground">
        Results then show who passed. Leave it empty for no pass mark.
      </p>
    </fieldset>
  )
}
