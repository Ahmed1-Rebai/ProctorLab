import { Logo } from '@proctorlab/ui/brand/Logo'
import { Button } from '@proctorlab/ui/components/button'
import { ThemeToggle } from '@proctorlab/ui/components/ThemeToggle'
import { ExamRunner } from '@proctorlab/ui/exam/ExamRunner'
import { Link, useParams } from 'react-router'

/**
 * Taking an exam in the browser: the exam and nothing else. No sidebar and no navigation, so that the time left and
 * Submit are the only things that stay on screen (the Secure Client shows the same screen in its own window).
 */
export function AttemptPage() {
  const { attemptId = '' } = useParams()
  return (
    <div className="min-h-svh bg-background">
      <header className="border-b bg-card">
        <div className="mx-auto flex h-12 max-w-6xl items-center justify-between px-4">
          <Logo className="h-6" />
          <ThemeToggle size="sm" />
        </div>
      </header>
      <main id="main" className="mx-auto w-full max-w-6xl px-4 py-6">
        <ExamRunner attemptId={attemptId}
          exitAction={<Button asChild variant="outline"><Link to="/">Back to my exams</Link></Button>} />
      </main>
    </div>
  )
}
