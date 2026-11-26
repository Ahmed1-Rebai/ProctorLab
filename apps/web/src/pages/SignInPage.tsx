import { BadgeCheckIcon, CodeXmlIcon, ScanFaceIcon, type LucideIcon } from 'lucide-react'
import { Logo } from '@proctorlab/ui/brand/Logo'
import { Button } from '@proctorlab/ui/components/button'
import { ThemeToggle } from '@proctorlab/ui/components/ThemeToggle'

const POINTS: { icon: LucideIcon; title: string; text: string }[] = [
  { icon: CodeXmlIcon, title: 'Real projects, not puzzles', text: 'Each candidate codes in their own VS Code, built from your environment, with no internet.' },
  { icon: ScanFaceIcon, title: 'Identity, room and screen checked', text: 'A live selfie and ID on the phone, then camera, screens and programs watched on the candidate’s computer.' },
  { icon: BadgeCheckIcon, title: 'Graded, then certified', text: 'Hidden tests grade every submission; passing candidates get a certificate anyone can verify.' },
]

export function SignInPage({ error, onSignIn, onSignUp }: { error?: Error; onSignIn: () => void; onSignUp: () => void }) {
  return (
    <div className="relative grid min-h-svh bg-background lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
      <div className="absolute top-4 right-4 z-20 sm:top-6 sm:right-6">
        <ThemeToggle />
      </div>
      <aside className="relative hidden flex-col justify-between overflow-hidden bg-sidebar p-12 text-sidebar-foreground lg:flex">
        <a href="/" aria-label="ProctorLab home" className="self-start rounded-md"><Logo onDark className="h-9" /></a>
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
        <p className="text-xs text-sidebar-muted">For universities, hiring teams, certification centres and trainers.</p>
      </aside>

      <main className="flex flex-col items-center justify-center p-6 sm:p-12">
        <div className="w-full max-w-sm space-y-8">
          <a href="/" aria-label="ProctorLab home" className="w-fit rounded-md lg:hidden"><Logo className="h-9" /></a>
          <div className="space-y-2">
            <h1 className="type-title">Welcome to ProctorLab</h1>
            <p className="text-muted-foreground">Create exams, watch a session live, or take the exam you were invited to.</p>
          </div>
          {error && (
            <p role="alert" className="rounded-lg border border-destructive/30 bg-destructive/5 px-3 py-2 text-sm text-destructive">
              {error.message}
            </p>
          )}
          <div className="space-y-3">
            <Button size="lg" className="h-11 w-full text-[0.9375rem]" onClick={onSignIn}>
              {error ? 'Try again' : 'Sign in'}
            </Button>
            <Button size="lg" variant="outline" className="h-11 w-full text-[0.9375rem]" onClick={onSignUp}>
              Create an account
            </Button>
            <p className="text-center text-sm text-muted-foreground">
              Organizing exams? <a href="/pricing" className="font-medium text-primary hover:underline">See the pricing</a>: your first session is free.
            </p>
          </div>
          <p className="text-xs text-muted-foreground">
            Taking an exam in the Secure Client? Open it from the link in your exam list; you do not need to sign in there again.
          </p>
        </div>
      </main>
    </div>
  )
}
