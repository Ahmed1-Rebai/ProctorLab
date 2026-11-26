import { CheckCircle2Icon, ChevronDownIcon, CreditCardIcon, DownloadIcon, FileTextIcon, GiftIcon, UsersIcon } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { toast } from 'sonner'
import { downloadInvoice, useCheckout, useSessionBilling } from '@/api/queries'
import { formatMoney, QuoteSummary } from '@/components/billing/QuoteSummary'
import { formatDateTime, plural } from '@/components/format'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { cn } from '@proctorlab/ui/lib/utils'

const STATUS: Record<string, { label: string; variant: 'success' | 'outline' | 'destructive' }> = {
  DUE: { label: 'To pay', variant: 'destructive' },
  PAID: { label: 'Paid', variant: 'success' },
  FREE: { label: 'Free', variant: 'success' },
  NO_CANDIDATES: { label: 'No candidates yet', variant: 'outline' },
  CONTRACT: { label: 'Under contract', variant: 'outline' },
}

/**
 * What the session costs, and its payment: the session cannot open to its candidates before it is paid (or free). Shown to
 * organizations that pay per session; one line for those under a contract.
 */
export function SessionPayment({ sessionId }: { sessionId: string }) {
  const navigate = useNavigate()
  const { data: billing, error, isPending } = useSessionBilling(sessionId)
  const checkout = useCheckout(sessionId)
  const [details, setDetails] = useState(false)

  if (isPending) return <Skeleton className="h-28 w-full rounded-xl" />
  if (error) return <ProblemMessage error={error} />
  if (billing.status === 'CONTRACT') return null

  const status = STATUS[billing.status] ?? STATUS.DUE
  const currency = billing.quote.currency
  const due = billing.status === 'DUE'
  const paidSomething = Number(billing.paid) > 0

  return (
    <section aria-labelledby="payment-title"
      className={cn('sheet overflow-hidden', due && 'ring-1 ring-destructive/40')}>
      <div className="flex flex-wrap items-center gap-4 p-5">
        <span className={cn('grid size-11 shrink-0 place-items-center rounded-full',
          due ? 'bg-destructive/10 text-destructive' : billing.status === 'FREE' ? 'bg-success/15 text-success' : 'bg-accent text-primary')}>
          {billing.status === 'FREE' ? <GiftIcon className="size-5" /> : billing.status === 'PAID' ? <CheckCircle2Icon className="size-5" />
            : billing.status === 'NO_CANDIDATES' ? <UsersIcon className="size-5" /> : <CreditCardIcon className="size-5" />}
        </span>
        <div className="min-w-0 flex-1 space-y-0.5">
          <div className="flex flex-wrap items-center gap-2">
            <h2 id="payment-title" className="font-semibold">Payment</h2>
            <Badge variant={status.variant}>{status.label}</Badge>
          </div>
          <p className="text-sm text-muted-foreground">
            {billing.status === 'NO_CANDIDATES' && 'Invite the candidates: the price depends on how many sit the exam.'}
            {billing.status === 'FREE' && `Your first session: ${billing.quote.candidates === 1 ? 'its candidate is' : `its ${plural(billing.quote.candidates, 'candidate')} are`} free.`}
            {billing.status === 'PAID' && `Paid for ${billing.quote.candidates} candidates. They can start when the session opens.`}
            {due && (paidSomething
              ? `${billing.quote.candidates} candidates now: pay the difference so that every one of them can start.`
              : `Candidates cannot start until it is paid. ${billing.quote.candidates} candidates, ${formatMoney(Number(billing.quote.perCandidate), currency)} each before discounts.`)}
          </p>
        </div>
        {due && (
          <Button size="lg" disabled={checkout.isPending} onClick={() => checkout.mutate(undefined, {
            onSuccess: (payment) => navigate(`/checkout/${payment.id}`),
            onError: (e) => toast.error(e.message),
          })}>
            <CreditCardIcon /> Pay {formatMoney(Number(billing.due), currency)}
          </Button>
        )}
        {billing.status !== 'NO_CANDIDATES' && (
          <Button variant="ghost" size="sm" aria-expanded={details} onClick={() => setDetails(!details)}>
            Details <ChevronDownIcon className={cn('transition-transform', details && 'rotate-180')} />
          </Button>
        )}
      </div>
      {details && (
        <div className="grid gap-6 border-t bg-muted/20 p-5 md:grid-cols-2">
          <QuoteSummary quote={billing.quote} />
          <div className="space-y-3">
            <h3 className="text-sm font-semibold">Payments</h3>
            {billing.payments.filter((p) => p.status === 'SUCCEEDED').length === 0 ? (
              <p className="text-sm text-muted-foreground">None yet.</p>
            ) : (
              <ul className="divide-y rounded-lg border bg-card text-sm">
                {billing.payments.filter((p) => p.status === 'SUCCEEDED').map((p) => (
                  <li key={p.id} className="flex items-center gap-3 px-3 py-2.5">
                    <FileTextIcon className="size-4 shrink-0 text-muted-foreground" />
                    <span className="min-w-0 flex-1">
                      <span className="block font-medium">{p.invoiceNumber}</span>
                      <span className="block text-xs text-muted-foreground">{p.paidAt && formatDateTime(p.paidAt)}, {p.card}</span>
                    </span>
                    <span className="tabular-nums">{formatMoney(Number(p.total), p.currency)}</span>
                    <Button variant="ghost" size="icon-sm" aria-label={`Download invoice ${p.invoiceNumber}`}
                      onClick={() => downloadInvoice(p.id, p.invoiceNumber!).catch((e) => toast.error(e.message))}>
                      <DownloadIcon />
                    </Button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      )}
    </section>
  )
}
