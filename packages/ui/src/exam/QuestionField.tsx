import { CheckIcon, CircleAlertIcon, LoaderIcon } from 'lucide-react'
import { useQuestionImage, type Question } from '@proctorlab/api-client'
import { QuestionPicture } from '@proctorlab/ui/exam/QuestionPicture'
import { QuestionSheet } from '@proctorlab/ui/exam/QuestionSheet'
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
  const option = 'flex cursor-pointer items-center gap-3 rounded-lg border px-3.5 py-3 text-[0.9375rem] font-normal transition-colors hover:border-input hover:bg-accent/40 has-[[data-state=checked]]:border-primary has-[[data-state=checked]]:bg-accent'
  return (
    <fieldset id={`question-${number}`} data-question={number} className="min-w-0 scroll-mt-28">
      <legend className="sr-only">Question {number}</legend>
      <QuestionSheet number={number} prompt={question.prompt} points={question.points}>
        {question.hasImage && (
          <QuestionPicture src={picture.data} loading={picture.isPending} failed={picture.isError} label={`Picture for question ${number}`} />
        )}
        <div className="space-y-2">
          <p className="text-sm text-muted-foreground">{question.multipleAnswers ? 'Select every correct answer.' : 'Select one answer.'}</p>
          {question.multipleAnswers ? (
            question.options.map((o) => (
              <Label key={o.id} htmlFor={`${name}-${o.id}`} className={option}>
                <Checkbox id={`${name}-${o.id}`} checked={selected.includes(o.id)}
                  onCheckedChange={(checked) => onChange(checked === true
                    ? [...selected, o.id]
                    : selected.filter((id) => id !== o.id))} />
                {o.text}
              </Label>
            ))
          ) : (
            <RadioGroup value={selected[0] ?? ''} onValueChange={(value) => onChange([value])} className="gap-2">
              {question.options.map((o) => (
                <Label key={o.id} htmlFor={`${name}-${o.id}`} className={option}>
                  <RadioGroupItem id={`${name}-${o.id}`} value={o.id} />
                  {o.text}
                </Label>
              ))}
            </RadioGroup>
          )}
          <div className="h-4" aria-live="polite"><SaveIndicator state={saveState} /></div>
        </div>
      </QuestionSheet>
    </fieldset>
  )
}
