import { CheckIcon, CodeXmlIcon, PencilIcon, Trash2Icon } from 'lucide-react'
import { useEnvironments, useExamImage, type ItemView } from '@/api/queries'
import { QuestionPicture } from '@proctorlab/ui/exam/QuestionPicture'
import { formatPoints } from '@/components/format'
import { Badge } from '@proctorlab/ui/components/badge'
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
  return (
    <article className="space-y-4 rounded-xl border bg-card p-5 shadow-xs">
      <header className="flex items-start gap-4">
        <span className="grid size-7 shrink-0 place-items-center rounded-md bg-accent text-sm font-semibold">
          {item.position + 1}
        </span>
        <p className="flex-1 font-medium whitespace-pre-line">{content.prompt}</p>
        <Badge variant="secondary">{formatPoints(item.points)}</Badge>
      </header>
      {content.imageId && (
        <div className="pl-11">
          <QuestionPicture src={picture.data} loading={picture.isPending} failed={picture.isError} label={`Picture for question ${item.position + 1}`} />
        </div>
      )}
      {content.type === 'CODING' && (
        <p className="flex items-center gap-2 pl-11 text-sm text-muted-foreground">
          <CodeXmlIcon className="size-4" /> Coding task in {environment ? <strong className="font-medium text-foreground">{environment.name}</strong> : 'an environment'}
          · graded automatically once the exam is over
        </p>
      )}
      {content.type === 'CODING' && <ReferenceCheck examId={examId} item={item} />}
      <ul className="grid gap-2 pl-11 sm:grid-cols-2">
        {options.map((option) => (
          <li key={option.id}
            className={cn('flex items-center gap-2 rounded-md border px-3 py-2 text-sm',
              option.correct && 'border-success/40 bg-success/10')}>
            <span className="font-mono text-muted-foreground uppercase">{option.id}</span>
            <span className="flex-1">{option.text}</span>
            {option.correct && <CheckIcon className="size-4 text-success" aria-label="Correct answer" />}
          </li>
        ))}
      </ul>
      <footer className="flex items-center gap-2 pl-11">
        {multipleAnswers && <Badge variant="outline">Several correct answers</Badge>}
        {content.type === 'CODING' && <Badge variant="outline">Coding</Badge>}
        <div className="ml-auto flex gap-1">
          <Button variant="ghost" size="sm" onClick={onEdit}><PencilIcon /> Edit</Button>
          <ConfirmDelete title={`Delete question ${item.position + 1}?`}
            description="The question and its answer key are removed from this exam." onConfirm={onDelete}>
            <Button variant="ghost" size="sm" className="text-destructive" disabled={deleting}>
              <Trash2Icon /> Delete
            </Button>
          </ConfirmDelete>
        </div>
      </footer>
    </article>
  )
}
