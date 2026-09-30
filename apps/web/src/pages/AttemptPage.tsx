import { Button } from '@proctorlab/ui/components/button'
import { ExamRunner } from '@proctorlab/ui/exam/ExamRunner'
import { Link, useParams } from 'react-router'

export function AttemptPage() {
  const { attemptId = '' } = useParams()
  return (
    <ExamRunner attemptId={attemptId}
      exitAction={<Button asChild variant="outline"><Link to="/">Back to my exams</Link></Button>} />
  )
}
