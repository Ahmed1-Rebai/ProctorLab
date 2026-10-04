import { useNavigate } from 'react-router'
import { toast } from 'sonner'
import { useCreateExam } from '@/api/queries'
import { ExamForm } from '@/components/exam/ExamForm'
import { Card, CardContent } from '@proctorlab/ui/components/card'
import { PageHeader } from '@/components/PageHeader'

export function NewExamPage() {
  const navigate = useNavigate()
  const create = useCreateExam()

  return (
    <div className="max-w-2xl space-y-8">
      <PageHeader back={{ to: '/exams', label: 'Exams' }} title="New exam"
        description="Start with the basics. You add the questions and the coding task on the next screen." />
      <Card className="shadow-sheet">
      <CardContent>
        <ExamForm submitLabel="Create exam" pending={create.isPending} error={create.error}
          onCancel={() => navigate('/exams')}
          onSubmit={(exam) => create.mutate(exam, {
            onSuccess: (created) => {
              toast.success('Exam created')
              navigate(`/exams/${created.id}`)
            },
          })} />
      </CardContent>
      </Card>
    </div>
  )
}
