import { useNavigate } from 'react-router'
import { toast } from 'sonner'
import { useCreateExam } from '@/api/queries'
import { ExamForm } from '@/components/exam/ExamForm'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@proctorlab/ui/components/card'

export function NewExamPage() {
  const navigate = useNavigate()
  const create = useCreateExam()

  return (
    <Card className="mx-auto max-w-2xl">
      <CardHeader>
        <CardTitle>New exam</CardTitle>
        <CardDescription>Start with the basics. You will add questions on the next screen.</CardDescription>
      </CardHeader>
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
  )
}
