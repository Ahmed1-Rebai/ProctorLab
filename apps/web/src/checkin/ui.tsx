import { CameraIcon, CircleAlertIcon, CircleCheckIcon, EyeIcon } from 'lucide-react'
import { useRef, type ReactNode } from 'react'
import { Logo } from '@proctorlab/ui/brand/Logo'
import { Button } from '@proctorlab/ui/components/button'
import { cn } from '@proctorlab/ui/lib/utils'
import type { Box, CheckView } from './api'

/** The phone's page: the logo and the exam, the steps, the content, and the action within reach of the thumb. */
export function Shell({ exam, step, steps, children, footer, dark = false }: {
  exam?: string
  step?: number
  steps?: string[]
  children: ReactNode
  footer?: ReactNode
  /** A camera screen: navy in both themes, like a viewfinder. */
  dark?: boolean
}) {
  return (
    <div className={cn('flex min-h-svh flex-col', dark ? 'dark bg-sidebar text-sidebar-accent-foreground' : 'bg-background text-foreground')}>
      <header className="mx-auto flex w-full max-w-md items-center gap-3 px-4 pt-[max(1rem,env(safe-area-inset-top))]">
        <Logo variant="mark" onDark={dark} className="h-7" />
        <div className="min-w-0 flex-1">
          <p className="text-xs text-muted-foreground">Check-in</p>
          {exam && <p className="truncate text-sm font-medium">{exam}</p>}
        </div>
      </header>
      {steps && step !== undefined && <Steps steps={steps} current={step} />}
      <main className="mx-auto flex w-full max-w-md flex-1 flex-col px-4 pb-4">{children}</main>
      {footer && (
        <footer className={cn('sticky bottom-0 mx-auto w-full max-w-md space-y-2 px-4 pt-3 pb-[max(1rem,env(safe-area-inset-bottom))]',
          dark ? 'bg-sidebar' : 'bg-background')}>
          {footer}
        </footer>
      )}
    </div>
  )
}

/** Where the candidate is in the check-in: one segment per step, filled once done. */
function Steps({ steps, current }: { steps: string[]; current: number }) {
  return (
    <nav aria-label="Check-in steps" className="mx-auto mt-4 w-full max-w-md px-4">
      <ol className="flex gap-1.5">
        {steps.map((label, i) => (
          <li key={label} className="flex-1" aria-current={i === current ? 'step' : undefined}>
            <span className={cn('block h-1 rounded-full transition-colors duration-500',
              i < current ? 'bg-success' : i === current ? 'bg-primary' : 'bg-muted-foreground/25')} />
            <span className={cn('mt-1.5 block text-[0.6875rem]', i === current ? 'font-medium' : 'text-muted-foreground')}>{label}</span>
          </li>
        ))}
      </ol>
    </nav>
  )
}

/** A big button for the bottom of the screen. */
export function MainButton(props: React.ComponentProps<typeof Button>) {
  return <Button size="lg" {...props} className={cn('h-12 w-full text-base', props.className)} />
}

/** The camera's picture, with a guide drawn over it. {@code mirrored}: the front camera, shown as a mirror. */
export function Viewfinder({ videoRef, mirrored, aspect, children }: {
  videoRef: React.RefObject<HTMLVideoElement | null>
  mirrored?: boolean
  aspect: string
  children?: ReactNode
}) {
  return (
    <div className="relative mt-4 w-full overflow-hidden rounded-2xl bg-black" style={{ aspectRatio: aspect }}>
      <video ref={videoRef} playsInline muted autoPlay className={cn('absolute inset-0 size-full object-cover', mirrored && '-scale-x-100')} />
      {children}
    </div>
  )
}

/** The photo the server checked, with what it found outlined. */
export function CheckedPhoto({ src, boxes, alt }: { src: string; boxes: (Box & { failed: boolean })[]; alt: string }) {
  return (
    <figure className="relative mt-4 overflow-hidden rounded-2xl bg-black">
      <img src={src} alt={alt} className="block w-full" />
      {boxes.map((box, i) => (
        <span
          key={i}
          className={cn('absolute rounded-md border-2', box.failed ? 'border-destructive' : 'border-warning')}
          style={{ left: `${box.x * 100}%`, top: `${box.y * 100}%`, width: `${box.width * 100}%`, height: `${box.height * 100}%` }}
        >
          <span className={cn('absolute -top-6 left-0 rounded px-1.5 py-0.5 text-[0.6875rem] font-medium whitespace-nowrap text-primary-foreground',
            box.failed ? 'bg-destructive' : 'bg-warning')}>
            {box.label}
          </span>
        </span>
      ))}
    </figure>
  )
}

/** What the server decided about a photo, and what to do now. */
export function Verdict({ check, passedText }: { check: CheckView; passedText: string }) {
  const failed = check.status === 'FAILED'
  const review = check.status === 'REVIEW'
  const issues = check.issues.filter((i) => i.status !== 'PASSED')
  const Icon = failed ? CircleAlertIcon : review ? EyeIcon : CircleCheckIcon
  return (
    <section aria-live="polite" className={cn('mt-4 rounded-2xl border p-4',
      failed ? 'border-destructive/40 bg-destructive/10' : review ? 'border-warning/50 bg-warning/10' : 'border-success/40 bg-success/10')}>
      <div className="flex items-start gap-3">
        <Icon className={cn('mt-0.5 size-5 shrink-0', failed ? 'text-destructive' : review ? 'text-warning' : 'text-success')} />
        <div className="space-y-2">
          <p className="font-medium">
            {failed ? 'Take this photo again' : review ? 'A proctor will look at this photo' : passedText}
          </p>
          {issues.length > 0 && (
            <ul className="space-y-1.5 text-sm text-muted-foreground">
              {issues.map((issue) => <li key={issue.code}>{issue.message}</li>)}
            </ul>
          )}
          {failed && check.triesLeft > 0 && (
            <p className="text-xs text-muted-foreground">
              {check.triesLeft === 1 ? 'One more try' : `${check.triesLeft} more tries`}, then a proctor checks it instead.
            </p>
          )}
        </div>
      </div>
    </section>
  )
}

/**
 * Without a live camera (no HTTPS, or the camera refused): the phone's own camera app takes the photo. The flow is the
 * same, without the live guidance.
 */
export function FileCapture({ facing, label, onPhoto, disabled }: {
  facing: 'user' | 'environment'
  label: string
  onPhoto: (file: File) => void
  disabled?: boolean
}) {
  const input = useRef<HTMLInputElement>(null)
  return (
    <>
      <input ref={input} type="file" accept="image/*" capture={facing} className="sr-only" tabIndex={-1}
        onChange={(e) => {
          const file = e.target.files?.[0]
          e.target.value = ''
          if (file) onPhoto(file)
        }} />
      <MainButton disabled={disabled} onClick={() => input.current?.click()}><CameraIcon /> {label}</MainButton>
    </>
  )
}

/** The boxes of a check's issues, for {@link CheckedPhoto}. */
export function boxesOf(check: CheckView) {
  return check.issues.flatMap((issue) => issue.boxes.map((box) => ({ ...box, failed: issue.status === 'FAILED' })))
}
