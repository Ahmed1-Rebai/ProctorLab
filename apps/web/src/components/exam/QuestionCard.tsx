import { CheckIcon, CodeXmlIcon, PencilIcon, Trash2Icon } from 'lucide-react'
import { useEnvironments, useExamImage, type ItemView } from '@/api/queries'
import { QuestionPicture } from '@proctorlab/ui/exam/QuestionPicture'
import { QuestionSheet } from '@proctorlab/ui/exam/QuestionSheet'
import { Button } from '@proctorlab/ui/components/button'
import { ConfirmDelete } from './ConfirmDelete'
import { ReferenceCheck } from './ReferenceCheck'
import { cn } from '@proctorlab/ui/lib/utils'

type Props = { examId: string; item: ItemView; onEdit: () => void; onDelete: () => void; deleting: boolean }

export function QuestionCard({ examId, item, onEdit, onDelete, deleting }: Props) {
  const environments = useEnvironments()
  const picture = useExamImage(examId, item.content.imageId)
  const content = item.content
  const options = content.type === 'MCQ' ? content.options : []
  const multipleAnswers = content.type === 'MCQ' && content.multipleAnswers
  const environment = content.type === 'CODING' ? environments.data?.find((e) => e.id === content.environmentId) : undefined
  const number = item.position + 1
  return (
    <article aria-label={`Question ${number}`}>
      <QuestionSheet number={number} prompt={content.prompt} points={item.points}
        actions={<>
          <Button variant="ghost" size="sm" onClick={onEdit}><PencilIcon /> Edit</Button>
          <ConfirmDelete title={`Delete question ${number}?`}
            description="The question and its answer key are removed from this exam." onConfirm={onDelete}>
            <Button variant="ghost" size="icon-sm" className="text-muted-foreground hover:text-destructive" disabled={deleting}
              aria-label={`Delete question ${number}`}>
              <Trash2Icon />
            </Button>
          </ConfirmDelete>
        </>}>
        {content.imageId && (
          <QuestionPicture src={picture.data} loading={picture.isPending} failed={picture.isError} label={`Picture for question ${number}`} />
        )}
        {content.type === 'CODING' && (
          <p className="text-sm text-muted-foreground">
            <CodeXmlIcon className="mr-1.5 inline size-4 align-[-0.2em]" aria-hidden />
            Coding task in {environment ? <strong className="font-medium text-foreground">{environment.name}</strong> : 'an environment'},
            graded by hidden tests once the exam is over
          </p>
        )}
        {content.type === 'CODING' && <ReferenceCheck examId={examId} item={item} />}
        {options.length > 0 && (
          <ul className="grid gap-2 sm:grid-cols-2">
            {options.map((option) => (
              <li key={option.id}
                className={cn('flex items-center gap-3 rounded-lg border px-3 py-2 text-sm',
                  option.correct && 'border-success/40 bg-success/10')}>
                <span className="font-mono text-muted-foreground uppercase">{option.id}</span>
                <span className="flex-1">{option.text}</span>
                {option.correct && <CheckIcon className="size-4 text-success" aria-label="Correct answer" />}
              </li>
            ))}
          </ul>
        )}
        {multipleAnswers && <p className="text-sm text-muted-foreground">Several answers are correct: candidates select all of them.</p>}
      </QuestionSheet>
    </article>
  )
}
