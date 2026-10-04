import { CheckIcon, CircleAlertIcon, LoaderIcon } from 'lucide-react'
import { useQuestionImage, type Question } from '@proctorlab/api-client'
import { QuestionPicture } from '@proctorlab/ui/exam/QuestionPicture'
import { formatPoints } from '@proctorlab/ui/lib/format'
import { Badge } from '@proctorlab/ui/components/badge'
import { Checkbox } from '@proctorlab/ui/components/checkbox'
import { Label } from '@proctorlab/ui/components/label'
import { RadioGroup, RadioGroupItem } from '@proctorlab/ui/components/radio-group'

export type SaveState = 'saving' | 'saved' | 'error'

type Props = {
  attemptId: string
  question: Question
  number: number
  selected: string[]
  saveState?: SaveState
  onChange: (selected: string[]) => void
}

function SaveIndicator({ state }: { state?: SaveState }) {
  if (state === 'saving') return <span className="inline-flex items-center gap-1 text-xs text-muted-foreground"><LoaderIcon className="size-3 animate-spin" /> Saving</span>
  if (state === 'saved') return <span className="inline-flex items-center gap-1 text-xs text-success"><CheckIcon className="size-3" /> Saved</span>
  if (state === 'error') return <span className="inline-flex items-center gap-1 text-xs text-destructive"><CircleAlertIcon className="size-3" /> Not saved, choose again</span>
  return null
}

/** One question as the candidate sees it: radio buttons for one answer, checkboxes for several. */
export function QuestionField({ attemptId, question, number, selected, saveState, onChange }: Props) {
  const name = `question-${question.id}`
  const picture = useQuestionImage(attemptId, question.id, question.hasImage)
  return (
    <fieldset className="space-y-4 rounded-xl border bg-card p-5">
      <legend className="sr-only">Question {number}</legend>
      <div className="flex items-start gap-4">
        <span className="grid size-7 shrink-0 place-items-center rounded-md bg-accent text-sm font-semibold">{number}</span>
        <p className="flex-1 font-medium whitespace-pre-line">{question.prompt}</p>
        <Badge variant="secondary">{formatPoints(question.points)}</Badge>
      </div>
      {question.hasImage && (
        <div className="pl-11">
          <QuestionPicture src={picture.data} loading={picture.isPending} failed={picture.isError} label={`Picture for question ${number}`} />
        </div>
      )}
      <div className="space-y-2 pl-11">
        <p className="text-xs text-muted-foreground">{question.multipleAnswers ? 'Select every correct answer.' : 'Select one answer.'}</p>
        {question.multipleAnswers ? (
          question.options.map((option) => (
            <Label key={option.id} htmlFor={`${name}-${option.id}`}
              className="flex cursor-pointer items-center gap-3 rounded-md border px-3 py-2.5 font-normal has-[[data-state=checked]]:border-primary has-[[data-state=checked]]:bg-accent">
              <Checkbox id={`${name}-${option.id}`} checked={selected.includes(option.id)}
                onCheckedChange={(checked) => onChange(checked === true
                  ? [...selected, option.id]
                  : selected.filter((id) => id !== option.id))} />
              {option.text}
            </Label>
          ))
        ) : (
          <RadioGroup value={selected[0] ?? ''} onValueChange={(value) => onChange([value])} className="gap-2">
            {question.options.map((option) => (
              <Label key={option.id} htmlFor={`${name}-${option.id}`}
                className="flex cursor-pointer items-center gap-3 rounded-md border px-3 py-2.5 font-normal has-[[data-state=checked]]:border-primary has-[[data-state=checked]]:bg-accent">
                <RadioGroupItem id={`${name}-${option.id}`} value={option.id} />
                {option.text}
              </Label>
            ))}
          </RadioGroup>
        )}
        <div className="h-4"><SaveIndicator state={saveState} /></div>
      </div>
    </fieldset>
  )
}
