import { CheckIcon, CircleAlertIcon, EyeIcon, SparklesIcon, XIcon } from 'lucide-react'
import { useState } from 'react'
import { toast } from 'sonner'
import { useCheckIns, useReviewCheckIn, type CheckInReview } from '@/api/queries'
import { formatDateTime } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Card, CardContent } from '@proctorlab/ui/components/card'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@proctorlab/ui/components/dialog'
import { Input } from '@proctorlab/ui/components/input'
import { cn } from '@proctorlab/ui/lib/utils'

const STATUS = {
  PENDING: { label: 'Waiting for you', variant: 'warning' },
  APPROVED: { label: 'Approved', variant: 'success' },
  REJECTED: { label: 'Rejected', variant: 'destructive' },
} as const

/**
 * Secure Client check-ins: the automatic checks (faces compared, room photos searched) with every photo, then approve (the
 * candidate's exam time starts) or reject with a reason (the candidate checks in again).
 */
export function CheckInReviews({ sessionId, live }: { sessionId: string; live: boolean }) {
  const { data: checkIns, error } = useCheckIns(sessionId, live)
  if (error) return <ProblemMessage error={error} />
  if (!checkIns?.length) return null
  const waiting = checkIns.filter((c) => c.status === 'PENDING').length
  return (
    <section className="space-y-4" aria-labelledby="checkins-title">
      <div className="flex items-center gap-3">
        <h2 id="checkins-title" className="type-heading">Check-ins</h2>
        {waiting > 0 && <Badge variant="warning">{waiting} waiting for you</Badge>}
      </div>
      <div className="grid gap-4 xl:grid-cols-2">
        {checkIns.map((checkIn) => <CheckInCard key={checkIn.attemptId} sessionId={sessionId} checkIn={checkIn} />)}
      </div>
    </section>
  )
}

function CheckInCard({ sessionId, checkIn }: { sessionId: string; checkIn: CheckInReview }) {
  const { approve, reject } = useReviewCheckIn(sessionId)
  const [rejecting, setRejecting] = useState(false)
  const [reason, setReason] = useState('')
  const status = STATUS[checkIn.status]
  const busy = approve.isPending || reject.isPending
  return (
    <Card data-checkin={checkIn.attemptId}>
      <CardContent className="space-y-3">
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <p className="truncate font-medium">{checkIn.name ?? checkIn.email ?? checkIn.candidateId}</p>
            <p className="truncate text-xs text-muted-foreground">{checkIn.email}, submitted {formatDateTime(checkIn.submittedAt)}</p>
          </div>
          <div className="flex shrink-0 items-center gap-2">
            {checkIn.decidedBy === 'AUTOMATIC' && (
              <Badge variant="outline" className="gap-1"><SparklesIcon className="size-3" /> Every check passed</Badge>
            )}
            <Badge variant={status.variant}>{status.label}</Badge>
          </div>
        </div>
        {checkIn.progress.checks.length > 0 ? <Checks checks={checkIn.progress.checks} name={checkIn.name ?? 'the candidate'} /> : (
        <div className="grid grid-cols-2 gap-2">
          <figure className="space-y-1">
            <Photo url={checkIn.selfieUrl} alt={`Selfie of ${checkIn.name ?? 'the candidate'}`} />
            <figcaption className="text-xs text-muted-foreground">Selfie</figcaption>
          </figure>
          <figure className="space-y-1">
            <Photo url={checkIn.idCardUrl} alt={`Student ID of ${checkIn.name ?? 'the candidate'}`} />
            <figcaption className="text-xs text-muted-foreground">Student ID</figcaption>
          </figure>
        </div>
        )}
        {checkIn.status === 'REJECTED' && checkIn.rejectReason && (
          <p className="text-sm text-muted-foreground">Reason given: {checkIn.rejectReason}</p>
        )}
        {checkIn.status === 'PENDING' && (rejecting ? (
          <form className="flex gap-2" onSubmit={(e) => {
            e.preventDefault()
            reject.mutate({ attemptId: checkIn.attemptId, reason: reason.trim() }, {
              onSuccess: () => toast.success('The candidate will check in again.'),
              onError: (err) => toast.error(err.message),
            })
          }}>
            <Input autoFocus value={reason} onChange={(e) => setReason(e.target.value)} maxLength={500}
              placeholder="Why, for the candidate (e.g. the document photo is blurred)" aria-label="Reason" />
            <Button type="submit" variant="destructive" disabled={busy || reason.trim() === ''}>Reject</Button>
            <Button type="button" variant="ghost" onClick={() => setRejecting(false)}>Cancel</Button>
          </form>
        ) : (
          <div className="flex gap-2">
            <Button disabled={busy} onClick={() => approve.mutate(checkIn.attemptId, {
              onSuccess: () => toast.success('Approved: the exam has started for this candidate.'),
              onError: (err) => toast.error(err.message),
            })}><CheckIcon /> Approve</Button>
            <Button variant="outline" disabled={busy} onClick={() => setRejecting(true)}><XIcon /> Reject…</Button>
          </div>
        ))}
      </CardContent>
    </Card>
  )
}

/** A check-in photo, or a note when it was deleted after the retention period. */
function Photo({ url, alt }: { url?: string | null; alt: string }) {
  if (!url) {
    return (
      <div className="flex aspect-4/3 w-full items-center justify-center rounded-md bg-muted p-2 text-center text-xs text-muted-foreground">
        Deleted after the retention period
      </div>
    )
  }
  return <img src={url} alt={alt} className="aspect-4/3 w-full rounded-md bg-muted object-cover" />
}

type Check = CheckInReview['progress']['checks'][number]

/** The checks in the order the candidate took them, as a proctor reads them. */
const KINDS: { kind: Check['kind']; label: string; scored?: boolean }[] = [
  { kind: 'SELFIE', label: 'Live selfie' },
  { kind: 'DOCUMENT', label: 'Identity document', scored: true },
  { kind: 'DESK_FACE', label: 'Webcam', scored: true },
  { kind: 'ROOM_NORTH', label: 'Wall in front' },
  { kind: 'ROOM_EAST', label: 'Wall to the right' },
  { kind: 'ROOM_SOUTH', label: 'Wall behind' },
  { kind: 'ROOM_WEST', label: 'Wall to the left' },
  { kind: 'ROOM_DESK', label: 'Desk' },
]

const DOCUMENT_TYPES: Record<string, string> = {
  NATIONAL_ID: 'ID card', PASSPORT: 'Passport', STUDENT_CARD: 'Student card', DRIVING_LICENCE: 'Driving licence', OTHER: 'Other document',
}

/** What the object model's labels are, in words. */
const FOUND: Record<string, string> = { person: 'Person', 'cell phone': 'Phone', book: 'Book or notes', remote: 'Device', tv: 'Screen', laptop: 'Computer' }

const VERDICT = {
  PASSED: { icon: CheckIcon, className: 'text-success', label: 'Passed' },
  REVIEW: { icon: EyeIcon, className: 'text-warning', label: 'For you to look at' },
  FAILED: { icon: CircleAlertIcon, className: 'text-destructive', label: 'Failed' },
} as const

/** Every automatic check of the check-in: its photo with what was found outlined, its verdict and, for faces, the similarity. */
function Checks({ checks, name }: { checks: Check[]; name: string }) {
  const [open, setOpen] = useState<Check>()
  const shown = KINDS.flatMap((k) => {
    const check = checks.find((c) => c.kind === k.kind)
    return check ? [{ ...k, check }] : []
  })
  const toLook = checks.filter((c) => c.status !== 'PASSED').length
  return (
    <div className="space-y-2">
      <p className="text-xs text-muted-foreground">
        {toLook === 0 ? 'Every automatic check passed.' : `${toLook} ${toLook === 1 ? 'check needs' : 'checks need'} your eyes.`}
        {' '}Similarity of faces: the same person from 0.36.
      </p>
      <ul className="grid grid-cols-2 gap-2 sm:grid-cols-4">
        {shown.map(({ kind, label, scored, check }) => {
          const verdict = VERDICT[check.status]
          const Icon = verdict.icon
          const type = typeof check.details.documentType === 'string' ? DOCUMENT_TYPES[check.details.documentType] : undefined
          return (
            <li key={kind} data-check={kind} data-status={check.status}>
              <button type="button" onClick={() => setOpen(check)} className="group w-full space-y-1 text-left"
                aria-label={`${label}: ${verdict.label}. Open the photo.`}>
                <Framed check={check} className="aspect-4/3 rounded-md ring-1 ring-border group-hover:ring-primary" />
                <span className="flex items-center gap-1 text-xs">
                  <Icon className={cn('size-3.5 shrink-0', verdict.className)} />
                  <span className="truncate font-medium">{type ?? label}</span>
                  {scored && check.score !== null && <span className="ml-auto text-muted-foreground tabular-nums">{check.score.toFixed(2)}</span>}
                </span>
              </button>
            </li>
          )
        })}
      </ul>
      <Dialog open={open !== undefined} onOpenChange={(value) => { if (!value) setOpen(undefined) }}>
        {open && (
          <DialogContent className="sm:max-w-3xl">
            <DialogHeader>
              <DialogTitle>{KINDS.find((k) => k.kind === open.kind)?.label} of {name}</DialogTitle>
              <DialogDescription>
                {VERDICT[open.status].label}
                {open.score !== null && KINDS.find((k) => k.kind === open.kind)?.scored ? ` · similarity ${open.score.toFixed(2)}` : ''}
                {open.tries > 1 ? ` · taken ${open.tries} times` : ''}
              </DialogDescription>
            </DialogHeader>
            <div className={cn('grid gap-2', open.photoUrls.length > 1 && 'grid-cols-3')}>
              {open.photoUrls.length > 1
                ? open.photoUrls.map((url, i) => <img key={url} src={url} alt={`Photo ${i + 1}`} className="max-h-[60vh] w-full rounded-md bg-muted object-contain" />)
                : <Framed check={open} large />}
            </div>
            {open.issues.filter((i) => i.status !== 'PASSED').length > 0 && (
              <ul className="space-y-1 text-sm">
                {open.issues.filter((i) => i.status !== 'PASSED').map((issue) => (
                  <li key={issue.code} className="flex gap-2">
                    <span className={cn('font-medium', VERDICT[issue.status].className)}>{issue.status === 'FAILED' ? 'Refused' : 'Unsure'}:</span>
                    <span className="text-muted-foreground">{issue.message}</span>
                  </li>
                ))}
              </ul>
            )}
          </DialogContent>
        )}
      </Dialog>
    </div>
  )
}

/** A check's first photo: a thumbnail, or (large) the whole photo with the boxes of what the server found drawn over it. */
function Framed({ check, className, large = false }: { check: Check; className?: string; large?: boolean }) {
  const url = check.photoUrls[0]
  if (!url) {
    return (
      <div className={cn('flex w-full items-center justify-center bg-muted p-2 text-center text-xs text-muted-foreground', className)}>
        Deleted after the retention period
      </div>
    )
  }
  const boxes = check.issues.flatMap((issue) => issue.boxes.map((box) => ({ ...box, failed: issue.status === 'FAILED' })))
  if (!large) {
    return (
      <div className={cn('w-full overflow-hidden bg-muted', className)}>
        <img src={url} alt="" className="size-full object-cover" />
      </div>
    )
  }
  return (
    <div className="relative mx-auto w-fit max-w-full overflow-hidden rounded-md bg-muted">
      <img src={url} alt="" className="block max-h-[65vh] w-auto max-w-full" />
      {boxes.map((box, i) => (
        <span key={i} className={cn('absolute rounded border-2', box.failed ? 'border-destructive' : 'border-warning')}
          style={{ left: `${box.x * 100}%`, top: `${box.y * 100}%`, width: `${box.width * 100}%`, height: `${box.height * 100}%` }}>
          <span className={cn('absolute -top-5 left-0 rounded px-1 text-[0.6875rem] font-medium whitespace-nowrap text-primary-foreground', box.failed ? 'bg-destructive' : 'bg-warning')}>
            {FOUND[box.label] ?? box.label} {Math.round(box.score * 100)} %
          </span>
        </span>
      ))}
    </div>
  )
}
