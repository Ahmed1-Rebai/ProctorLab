import { Button } from '@proctorlab/ui/components/button'
import { ExamRunner } from '@proctorlab/ui/exam/ExamRunner'
import { LogOutIcon } from 'lucide-react'

/** The exam itself, with the same screen as the web app. */
export function ExamScreen({ attemptId }: { attemptId: string }) {
  return (
    <ExamRunner attemptId={attemptId}
      exitAction={<Button variant="outline" onClick={() => void window.proctorlab.quit()}><LogOutIcon /> Close the Secure Client</Button>} />
  )
}
