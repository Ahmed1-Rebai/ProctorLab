import { PlusIcon, XIcon } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import type { ItemRequest, MultipleChoice } from '@/api/queries'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import { Checkbox } from '@proctorlab/ui/components/checkbox'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'
import { Textarea } from '@proctorlab/ui/components/textarea'
import { QuestionImageField } from './QuestionImageField'

type Option = MultipleChoice['options'][number]

const LETTERS = 'abcdefghij'
const MAX_OPTIONS = 10

const blank = (): { points: number; content: MultipleChoice } => ({
  points: 1,
  content: {
    type: 'MCQ',
    prompt: '',
    multipleAnswers: false,
    options: [
      { id: 'a', text: '', correct: true },
      { id: 'b', text: '', correct: false },
    ],
  },
})

type Props = {
  examId: string
  initial?: ItemRequest
  number: number
  pending: boolean
  error: unknown
  onSave: (item: ItemRequest) => void
  onCancel: () => void
}

/** Writes or edits one multiple-choice question. */
export function QuestionEditor({ examId, initial, number, pending, error, onSave, onCancel }: Props) {
  const [points, setPoints] = useState(initial?.points ?? 1)
  const [question, setQuestion] = useState<MultipleChoice>(initial?.content.type === 'MCQ' ? initial.content : blank().content)
  const { prompt, options, multipleAnswers = false } = question
  const correctCount = options.filter((o) => o.correct).length

  const setOptions = (next: Option[]) => setQuestion((q) => ({ ...q, options: next }))

  function toggleCorrect(id: string, checked: boolean) {
    setOptions(options.map((o) =>
      o.id === id ? { ...o, correct: checked } : multipleAnswers || !checked ? o : { ...o, correct: false }))
  }

  function addOption() {
    const id = [...LETTERS].find((letter) => !options.some((o) => o.id === letter))!
    setOptions([...options, { id, text: '', correct: false }])
  }

  function setMultiple(checked: boolean) {
    // Leaving multiple-answer mode keeps only the first correct option.
    const firstCorrect = options.find((o) => o.correct)?.id
    setQuestion((q) => ({
      ...q,
      multipleAnswers: checked,
      options: checked ? q.options : q.options.map((o) => ({ ...o, correct: o.id === firstCorrect })),
    }))
  }

  function submit(event: FormEvent) {
    event.preventDefault()
    onSave({
      points,
      content: { ...question, prompt: prompt.trim(), options: options.map((o) => ({ ...o, text: o.text.trim() })) },
    })
  }

  return (
    <form onSubmit={submit} className="space-y-5 rounded-xl border bg-card p-5 shadow-xs">
      <div className="flex items-baseline justify-between gap-4">
        <h3 className="font-semibold">Question {number}</h3>
        <div className="flex items-center gap-2">
          <Label htmlFor={`points-${number}`} className="text-muted-foreground">Points</Label>
          <Input id={`points-${number}`} type="number" min={0} max={1000} step={0.5} className="w-24"
            value={points} onChange={(e) => setPoints(Number(e.target.value))} required />
        </div>
      </div>

      <div className="space-y-2">
        <Label htmlFor={`prompt-${number}`}>Question</Label>
        <Textarea id={`prompt-${number}`} value={prompt} rows={2} maxLength={2000} required autoFocus
          placeholder="Which keyword creates a new object in Java?"
          onChange={(e) => setQuestion((q) => ({ ...q, prompt: e.target.value }))} />
      </div>

      <QuestionImageField examId={examId} imageId={question.imageId}
        onChange={(imageId) => setQuestion((q) => ({ ...q, imageId }))} />

      <fieldset className="space-y-2">
        <legend className="mb-2 text-sm font-medium">
          Options <span className="font-normal text-muted-foreground">(tick the correct {multipleAnswers ? 'answers' : 'answer'})</span>
        </legend>
        {options.map((option) => (
          <div key={option.id} className="flex items-center gap-3">
            <Checkbox id={`correct-${number}-${option.id}`} checked={option.correct}
              aria-label={`Option ${option.id.toUpperCase()} is correct`}
              onCheckedChange={(checked) => toggleCorrect(option.id, checked === true)} />
            <span className="w-4 font-mono text-sm text-muted-foreground uppercase">{option.id}</span>
            <Input value={option.text} maxLength={1000} required placeholder={`Option ${option.id.toUpperCase()}`}
              aria-label={`Option ${option.id.toUpperCase()}`}
              onChange={(e) => setOptions(options.map((o) => (o.id === option.id ? { ...o, text: e.target.value } : o)))} />
            <Button type="button" variant="ghost" size="icon" aria-label={`Remove option ${option.id.toUpperCase()}`}
              disabled={options.length <= 2} onClick={() => setOptions(options.filter((o) => o.id !== option.id))}>
              <XIcon />
            </Button>
          </div>
        ))}
        <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
          <Button type="button" variant="outline" size="sm" onClick={addOption} disabled={options.length >= MAX_OPTIONS}>
            <PlusIcon /> Add option
          </Button>
          <label className="flex items-center gap-2 text-sm">
            <Checkbox checked={multipleAnswers} onCheckedChange={(checked) => setMultiple(checked === true)} />
            Several answers can be correct
          </label>
        </div>
        {correctCount === 0 && <p className="text-sm text-destructive">Tick at least one correct answer.</p>}
      </fieldset>

      <ProblemMessage error={error} />
      <div className="flex gap-2">
        <Button type="submit" disabled={pending || correctCount === 0}>{pending ? 'Saving…' : 'Save question'}</Button>
        <Button type="button" variant="outline" onClick={onCancel}>Cancel</Button>
      </div>
    </form>
  )
}
