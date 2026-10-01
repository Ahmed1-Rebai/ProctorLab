import { CheckIcon, XIcon } from 'lucide-react'
import { useState } from 'react'
import { toast } from 'sonner'
import { useCheckIns, useReviewCheckIn, type CheckInReview } from '@/api/queries'
import { formatDateTime } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Card, CardContent } from '@proctorlab/ui/components/card'
import { Input } from '@proctorlab/ui/components/input'

const STATUS = {
  PENDING: { label: 'Waiting for you', variant: 'default' },
  APPROVED: { label: 'Approved', variant: 'secondary' },
  REJECTED: { label: 'Rejected', variant: 'outline' },
} as const

/**
 * Secure Client check-ins: compare the selfie with the student ID, then approve (the candidate's exam
 * time starts) or reject with a reason (the candidate takes the photos again).
 */
export function CheckInReviews({ sessionId, live }: { sessionId: string; live: boolean }) {
  const { data: checkIns, error } = useCheckIns(sessionId, live)
  if (error) return <ProblemMessage error={error} />
  if (!checkIns?.length) return null
  const waiting = checkIns.filter((c) => c.status === 'PENDING').length
  return (
    <section className="space-y-4" aria-labelledby="checkins-title">
      <div className="flex items-center gap-3">
        <h2 id="checkins-title" className="text-lg font-semibold">Check-ins</h2>
        {waiting > 0 && <Badge>{waiting} waiting</Badge>}
      </div>
      <div className="grid gap-4 md:grid-cols-2">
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
            <p className="truncate text-xs text-muted-foreground">{checkIn.email} · submitted {formatDateTime(checkIn.submittedAt)}</p>
          </div>
          <Badge variant={status.variant}>{status.label}</Badge>
        </div>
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
        {checkIn.status === 'REJECTED' && checkIn.rejectReason && (
          <p className="text-sm text-muted-foreground">Reason given: {checkIn.rejectReason}</p>
        )}
        {checkIn.status === 'PENDING' && (rejecting ? (
          <form className="flex gap-2" onSubmit={(e) => {
            e.preventDefault()
            reject.mutate({ attemptId: checkIn.attemptId, reason: reason.trim() }, {
              onSuccess: () => toast.success('The candidate will take the photos again.'),
              onError: (err) => toast.error(err.message),
            })
          }}>
            <Input autoFocus value={reason} onChange={(e) => setReason(e.target.value)} maxLength={500}
              placeholder="Why, for the candidate (e.g. the ID photo is blurred)" aria-label="Reason" />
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
