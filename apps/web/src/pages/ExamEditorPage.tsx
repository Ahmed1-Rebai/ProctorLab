import { ArchiveIcon, AwardIcon, ClockIcon, CodeXmlIcon, ListChecksIcon, PencilIcon, PlusIcon, ShieldCheckIcon, Trash2Icon } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { useExam, useItemMutations, useRestoreExam, useUpdateExam } from '@/api/queries'
import { PageHeader } from '@/components/PageHeader'
import { RemoveExamDialog } from '@/components/exam/RemoveExamDialog'
import { CodingEditor } from '@/components/exam/CodingEditor'
import { ExamForm } from '@/components/exam/ExamForm'
import { QuestionCard } from '@/components/exam/QuestionCard'
import { QuestionEditor } from '@/components/exam/QuestionEditor'
import { formatDuration, formatPoints, plural, SECURITY_LEVELS } from '@/components/format'
import { EmptyState } from '@proctorlab/ui/components/EmptyState'
import { Section } from '@proctorlab/ui/components/Section'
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
  const restore = useRestoreExam()
  const [removing, setRemoving] = useState(false)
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
      {exam.archived && (
        <div role="status" className="flex flex-wrap items-center gap-3 rounded-xl border border-warning/40 bg-warning/10 px-4 py-3 text-[0.9375rem]">
          <ArchiveIcon className="size-4 shrink-0 text-warning" />
          <p className="flex-1">This exam is archived: it is not in the list of exams, and its sessions and results are kept.</p>
          <Button size="sm" variant="outline" disabled={restore.isPending}
            onClick={() => restore.mutate(exam.id, { onSuccess: () => toast.success('Exam restored'), onError: (e) => toast.error(e.message) })}>
            Restore
          </Button>
        </div>
      )}

      {editing?.kind === 'details' ? (
        <Card>
          <CardContent>
            <ExamForm submitLabel="Save details" pending={updateExam.isPending} error={updateExam.error}
              initial={{ title: exam.title, description: exam.description ?? '', durationMinutes: exam.durationMinutes, securityLevel: exam.securityLevel, checkIn: exam.checkIn, result: exam.result }}
              onCancel={() => { setEditing(null); updateExam.reset() }}
              onSubmit={(details) => updateExam.mutate(details, {
                onSuccess: () => { toast.success('Details saved'); setEditing(null) },
              })} />
          </CardContent>
        </Card>
      ) : (
        <PageHeader
          back={{ to: '/exams', label: 'Exams' }}
          title={exam.title}
          description={exam.description ? <span className="whitespace-pre-line">{exam.description}</span> : undefined}
          meta={<>
            <span className="inline-flex items-center gap-1.5"><ClockIcon className="size-4" /> {formatDuration(exam.durationMinutes)}</span>
            <span className="inline-flex items-center gap-1.5"><ShieldCheckIcon className="size-4" /> {SECURITY_LEVELS[exam.securityLevel].label}</span>
            <span className="inline-flex items-center gap-1.5"><ListChecksIcon className="size-4" />
              {plural(exam.items.length, 'question')}, {formatPoints(exam.totalPoints)}</span>
            {exam.result.passingScore != null && (
              <span className="inline-flex items-center gap-1.5"><AwardIcon className="size-4" />
                Pass at {exam.result.passingScore}%{exam.result.certificate ? ', with a certificate' : ''}</span>
            )}
          </>}
          actions={<>
            <Button variant="outline" onClick={() => setEditing({ kind: 'details' })}><PencilIcon /> Edit details</Button>
            <Button variant="outline" asChild><Link to={`/exams/${exam.id}/certificate`}><AwardIcon /> Certificate</Link></Button>
            {!exam.archived && (
              <Button variant="outline" className="text-destructive hover:text-destructive" onClick={() => setRemoving(true)}>
                <Trash2Icon /> Remove
              </Button>
            )}
          </>}
        />
      )}
      <RemoveExamDialog exam={exam} open={removing} onOpenChange={setRemoving}
        onRemoved={(outcome) => { setRemoving(false); if (outcome === 'DELETED') navigate('/exams') }} />

      <Section id="exam-questions" title="Questions"
        description={exam.items.length > 0 ? `${plural(exam.items.length, 'question')}, ${formatPoints(exam.totalPoints)} in all.` : undefined}>
        {exam.items.length === 0 && editing?.kind !== 'new-question' && editing?.kind !== 'new-coding' && (
          <EmptyState compact title="No questions yet">
            Add a multiple-choice question, or a coding task that candidates solve in their own editor.
          </EmptyState>
        )}
        {exam.items.map((item) =>
          editing?.kind === 'question' && editing.id === item.id ? (
            item.content.type === 'CODING' ? (
              <CodingEditor key={item.id} examId={exam.id} number={item.position + 1} initial={{ points: item.points, content: item.content }}
                pending={items.update.isPending} error={items.update.error} onCancel={stopEditing}
                onSave={(body) => items.update.mutate({ itemId: item.id, body }, {
                  onSuccess: () => { toast.success('Coding task saved'); stopEditing() },
                })} />
            ) : (
              <QuestionEditor key={item.id} examId={exam.id} number={item.position + 1} initial={{ points: item.points, content: item.content }}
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
          <QuestionEditor examId={exam.id} number={exam.items.length + 1} pending={items.add.isPending} error={items.add.error}
            onCancel={stopEditing}
            onSave={(body) => items.add.mutate(body, {
              onSuccess: () => { toast.success('Question added'); stopEditing() },
            })} />
        ) : editing?.kind === 'new-coding' ? (
          <CodingEditor examId={exam.id} number={exam.items.length + 1} pending={items.add.isPending} error={items.add.error}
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
      </Section>

      <ExamSessions examId={exam.id} examTitle={exam.title} durationMinutes={exam.durationMinutes}
        questionCount={exam.items.length} />
    </div>
  )
}
