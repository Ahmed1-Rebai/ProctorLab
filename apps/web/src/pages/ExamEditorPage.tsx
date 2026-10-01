import { ChevronLeftIcon, ClockIcon, CodeXmlIcon, PencilIcon, PlusIcon, ShieldCheckIcon, Trash2Icon } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { useDeleteExam, useExam, useItemMutations, useUpdateExam } from '@/api/queries'
import { CodingEditor } from '@/components/exam/CodingEditor'
import { ConfirmDelete } from '@/components/exam/ConfirmDelete'
import { ExamForm } from '@/components/exam/ExamForm'
import { QuestionCard } from '@/components/exam/QuestionCard'
import { QuestionEditor } from '@/components/exam/QuestionEditor'
import { formatDuration, formatPoints, SECURITY_LEVELS } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { ExamSessions } from '@/components/session/ExamSessions'
import { Button } from '@proctorlab/ui/components/button'
import { Card, CardContent } from '@proctorlab/ui/components/card'
import { Skeleton } from '@proctorlab/ui/components/skeleton'

/** Which part of the page is being edited: the exam details, one question, or a new question. */
type Editing = { kind: 'details' } | { kind: 'question'; id: string } | { kind: 'new-question' } | { kind: 'new-coding' } | null

export function ExamEditorPage() {
  const { examId = '' } = useParams()
  const navigate = useNavigate()
  const { data: exam, error, isPending } = useExam(examId)
  const updateExam = useUpdateExam(examId)
  const deleteExam = useDeleteExam()
  const items = useItemMutations(examId)
  const [editing, setEditing] = useState<Editing>(null)

  if (isPending) return <Skeleton className="h-64 w-full" />
  if (error) {
    return (
      <div className="space-y-4">
        <ProblemMessage error={error} />
        <Button asChild variant="outline"><Link to="/exams">Back to exams</Link></Button>
      </div>
    )
  }

  const stopEditing = () => {
    setEditing(null)
    items.add.reset()
    items.update.reset()
  }

  return (
    <div className="space-y-8">
      <Link to="/exams" className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
        <ChevronLeftIcon className="size-4" /> Exams
      </Link>

      {editing?.kind === 'details' ? (
        <Card>
          <CardContent>
            <ExamForm submitLabel="Save details" pending={updateExam.isPending} error={updateExam.error}
              initial={{ title: exam.title, description: exam.description ?? '', durationMinutes: exam.durationMinutes, securityLevel: exam.securityLevel }}
              onCancel={() => { setEditing(null); updateExam.reset() }}
              onSubmit={(details) => updateExam.mutate(details, {
                onSuccess: () => { toast.success('Details saved'); setEditing(null) },
              })} />
          </CardContent>
        </Card>
      ) : (
        <header className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-2">
            <h1 className="text-2xl font-semibold tracking-tight">{exam.title}</h1>
            <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-muted-foreground">
              <span className="inline-flex items-center gap-1"><ClockIcon className="size-4" /> {formatDuration(exam.durationMinutes)}</span>
              <span className="inline-flex items-center gap-1"><ShieldCheckIcon className="size-4" /> {SECURITY_LEVELS[exam.securityLevel].label}</span>
              <span>{exam.items.length} {exam.items.length === 1 ? 'question' : 'questions'}</span>
              <span>{formatPoints(exam.totalPoints)} in total</span>
            </div>
            {exam.description && <p className="max-w-prose text-sm whitespace-pre-line">{exam.description}</p>}
          </div>
          <div className="flex gap-2">
            <Button variant="outline" onClick={() => setEditing({ kind: 'details' })}><PencilIcon /> Edit details</Button>
            <ConfirmDelete title={`Delete “${exam.title}”?`}
              description="The exam and all its questions are deleted. This cannot be undone."
              onConfirm={() => deleteExam.mutate(exam.id, {
                onSuccess: () => { toast.success('Exam deleted'); navigate('/exams') },
                onError: (e) => toast.error(e.message),
              })}>
              <Button variant="outline" className="text-destructive"><Trash2Icon /> Delete</Button>
            </ConfirmDelete>
          </div>
        </header>
      )}

      <section className="space-y-4">
        <h2 className="text-lg font-semibold">Questions</h2>
        {exam.items.length === 0 && editing?.kind !== 'new-question' && editing?.kind !== 'new-coding' && (
          <p className="rounded-xl border border-dashed bg-card p-8 text-center text-muted-foreground">
            No questions yet. Add the first one below.
          </p>
        )}
        {exam.items.map((item) =>
          editing?.kind === 'question' && editing.id === item.id ? (
            item.content.type === 'CODING' ? (
              <CodingEditor key={item.id} number={item.position + 1} initial={{ points: item.points, content: item.content }}
                pending={items.update.isPending} error={items.update.error} onCancel={stopEditing}
                onSave={(body) => items.update.mutate({ itemId: item.id, body }, {
                  onSuccess: () => { toast.success('Coding task saved'); stopEditing() },
                })} />
            ) : (
              <QuestionEditor key={item.id} number={item.position + 1} initial={{ points: item.points, content: item.content }}
                pending={items.update.isPending} error={items.update.error} onCancel={stopEditing}
                onSave={(body) => items.update.mutate({ itemId: item.id, body }, {
                  onSuccess: () => { toast.success('Question saved'); stopEditing() },
                })} />
            )
          ) : (
            <QuestionCard key={item.id} examId={exam.id} item={item} deleting={items.remove.isPending}
              onEdit={() => setEditing({ kind: 'question', id: item.id })}
              onDelete={() => items.remove.mutate(item.id, {
                onSuccess: () => toast.success('Question deleted'),
                onError: (e) => toast.error(e.message),
              })} />
          ),
        )}
        {editing?.kind === 'new-question' ? (
          <QuestionEditor number={exam.items.length + 1} pending={items.add.isPending} error={items.add.error}
            onCancel={stopEditing}
            onSave={(body) => items.add.mutate(body, {
              onSuccess: () => { toast.success('Question added'); stopEditing() },
            })} />
        ) : editing?.kind === 'new-coding' ? (
          <CodingEditor number={exam.items.length + 1} pending={items.add.isPending} error={items.add.error}
            onCancel={stopEditing}
            onSave={(body) => items.add.mutate(body, {
              onSuccess: () => { toast.success('Coding task added'); stopEditing() },
            })} />
        ) : (
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" onClick={() => setEditing({ kind: 'new-question' })}><PlusIcon /> Add question</Button>
            <Button variant="outline" onClick={() => setEditing({ kind: 'new-coding' })}
              disabled={exam.items.some((item) => item.content.type === 'CODING')}
              title={exam.items.some((item) => item.content.type === 'CODING') ? 'An exam has one coding task' : undefined}>
              <CodeXmlIcon /> Add coding task
            </Button>
          </div>
        )}
      </section>

      <ExamSessions examId={exam.id} examTitle={exam.title} durationMinutes={exam.durationMinutes}
        questionCount={exam.items.length} />
    </div>
  )
}
