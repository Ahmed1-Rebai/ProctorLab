import { CodeXmlIcon, ScanEyeIcon, ShieldCheckIcon, type LucideIcon } from 'lucide-react'
import { Logo } from '@proctorlab/ui/brand/Logo'
import { Button } from '@proctorlab/ui/components/button'

const POINTS: { icon: LucideIcon; title: string; text: string }[] = [
  { icon: CodeXmlIcon, title: 'Real projects, not puzzles', text: 'Each candidate codes in their own VS Code, built from your environment, with no internet.' },
  { icon: ScanEyeIcon, title: 'Proctored on the candidate’s computer', text: 'Screens, programs, camera and gaze are checked as they work; you see flags live, with photos.' },
  { icon: ShieldCheckIcon, title: 'Graded when time is up', text: 'Hidden tests run on every submission. The software flags, you decide.' },
]

export function SignInPage({ error, onSignIn }: { error?: Error; onSignIn: () => void }) {
  return (
    <div className="grid min-h-svh bg-background lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
      <aside className="relative hidden flex-col justify-between overflow-hidden bg-sidebar p-12 text-sidebar-foreground lg:flex">
        <Logo onDark className="h-9" />
        <div className="max-w-md space-y-8">
          <h2 className="text-[2rem] leading-tight font-semibold tracking-[-0.02em] text-sidebar-accent-foreground">
            Proctored exams in real development environments.
          </h2>
          <ul className="space-y-6">
            {POINTS.map(({ icon: Icon, title, text }) => (
              <li key={title} className="flex gap-4">
                <span className="grid size-10 shrink-0 place-items-center rounded-lg bg-sidebar-accent text-sidebar-primary">
                  <Icon className="size-5" />
                </span>
                <span>
                  <span className="block font-medium text-sidebar-accent-foreground">{title}</span>
                  <span className="block text-sm leading-relaxed text-sidebar-muted">{text}</span>
                </span>
              </li>
            ))}
          </ul>
        </div>
        <p className="text-xs text-sidebar-muted">Your institution manages your account.</p>
      </aside>

      <main className="flex flex-col items-center justify-center p-6 sm:p-12">
        <div className="w-full max-w-sm space-y-8">
          <Logo className="h-9 lg:hidden" />
          <div className="space-y-2">
            <h1 className="text-[1.75rem] leading-tight font-semibold tracking-[-0.02em]">Sign in</h1>
            <p className="text-muted-foreground">Use the account your institution gave you. Teachers, proctors and candidates sign in here.</p>
          </div>
          {error && (
            <p role="alert" className="rounded-lg border border-destructive/30 bg-destructive/5 px-3 py-2 text-sm text-destructive">
              {error.message}
            </p>
          )}
          <Button size="lg" className="h-11 w-full text-[0.9375rem]" onClick={onSignIn}>
            {error ? 'Try again' : 'Sign in with your institution'}
          </Button>
          <p className="text-xs text-muted-foreground">
            Taking an exam in the Secure Client? Open it from the link in your exam list; you do not need to sign in there again.
          </p>
        </div>
      </main>
    </div>
  )
}
