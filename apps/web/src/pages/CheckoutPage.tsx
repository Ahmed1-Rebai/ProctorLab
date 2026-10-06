import { ArrowLeftIcon, CheckCircle2Icon, CircleAlertIcon, CreditCardIcon, DownloadIcon, FlaskConicalIcon, LockIcon } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router'
import { toast } from 'sonner'
import { downloadInvoice, useConfirmPayment, usePay, usePayment, type PaymentView } from '@/api/queries'
import { formatMoney, QuoteSummary } from '@/components/billing/QuoteSummary'
import { Logo } from '@proctorlab/ui/brand/Logo'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@proctorlab/ui/components/dialog'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'
import { Skeleton } from '@proctorlab/ui/components/skeleton'

/** 4242424242424242 → 4242 4242 4242 4242 (at most 19 digits). */
const groupCard = (value: string) => value.replace(/\D/g, '').slice(0, 19).replace(/(\d{4})(?=\d)/g, '$1 ')

/** 1229 → 12/29 */
const formatExpiry = (value: string) => {
  const digits = value.replace(/\D/g, '').slice(0, 4)
  return digits.length > 2 ? `${digits.slice(0, 2)}/${digits.slice(2)}` : digits
}

function brand(number: string) {
  const digits = number.replace(/\D/g, '')
  if (digits.startsWith('4')) return 'Visa'
  if (/^(5[1-5]|2[2-7])/.test(digits)) return 'Mastercard'
  if (/^3[47]/.test(digits)) return 'Amex'
  return undefined
}

/**
 * The checkout of a session's payment: what it pays for on the left, the card on the right. With the test gateway, no money
 * moves: the test cards are shown and fill the form when clicked.
 */
export function CheckoutPage() {
  const { paymentId = '' } = useParams()
  const { data: payment, error, isPending } = usePayment(paymentId)

  if (isPending) return <div className="grid min-h-svh place-items-center"><Skeleton className="h-96 w-full max-w-4xl" /></div>
  if (error) return <div className="mx-auto max-w-xl p-10"><ProblemMessage error={error} /></div>

  return (
    <div className="grid min-h-svh lg:grid-cols-2">
      <Summary payment={payment} />
      <main className="flex items-start justify-center bg-background px-6 py-10 lg:items-center lg:py-16">
        <div className="w-full max-w-md">
          {payment.status === 'SUCCEEDED' ? <Paid payment={payment} /> : payment.status === 'CANCELED' ? (
            <div className="space-y-4">
              <h1 className="text-2xl font-semibold">This payment was replaced</h1>
              <p className="text-muted-foreground">A newer payment was started for this session. Pay from the session's page.</p>
              <Button asChild variant="outline"><Link to={`/sessions/${payment.sessionId}`}><ArrowLeftIcon /> Back to the session</Link></Button>
            </div>
          ) : <CardForm payment={payment} />}
        </div>
      </main>
    </div>
  )
}

/** The order: on the navy surface (its tokens switched to the dark palette, so the shared quote reads on it). */
function Summary({ payment }: { payment: PaymentView }) {
  return (
    <aside className="dark flex flex-col gap-10 bg-sidebar px-6 py-10 text-foreground lg:px-14 lg:py-16">
      <div className="flex items-center justify-between gap-4">
        <Link to={`/sessions/${payment.sessionId}`} className="inline-flex items-center gap-2 text-sm text-muted-foreground hover:text-foreground">
          <ArrowLeftIcon className="size-4" /> {payment.organization}
        </Link>
        <Logo onDark className="h-6" />
      </div>
      <div className="space-y-2">
        <p className="text-sm text-muted-foreground">Pay ProctorLab</p>
        <p className="text-4xl font-semibold tracking-tight tabular-nums">{formatMoney(Number(payment.total), payment.currency)}</p>
        <p className="text-sm text-muted-foreground">
          The session “{payment.sessionTitle}” ({payment.examTitle}), {payment.seats} candidates
        </p>
      </div>
      <div className="max-w-md space-y-4">
        <QuoteSummary quote={payment.quote} />
        {Number(payment.previouslyPaid) > 0 && (
          <div className="space-y-1.5 border-t pt-3 text-sm">
            <div className="flex justify-between text-muted-foreground">
              <span>Already paid for this session</span>
              <span className="tabular-nums">−{formatMoney(Number(payment.previouslyPaid), payment.currency)}</span>
            </div>
            <div className="flex justify-between text-base font-semibold">
              <span>To pay now, VAT included</span>
              <span className="tabular-nums">{formatMoney(Number(payment.total), payment.currency)}</span>
            </div>
          </div>
        )}
      </div>
    </aside>
  )
}

function CardForm({ payment }: { payment: PaymentView }) {
  const pay = usePay(payment.id)
  const [number, setNumber] = useState('')
  const [expiry, setExpiry] = useState('')
  const [cvc, setCvc] = useState('')
  const [holder, setHolder] = useState('')
  const kind = brand(number)

  function submit(event: FormEvent) {
    event.preventDefault()
    pay.mutate({ number, expiry, cvc, holder: holder.trim() })
  }

  function fill(card: string) {
    setNumber(groupCard(card))
    setExpiry(expiry || '12/30')
    setCvc(cvc || '123')
    setHolder(holder || 'Test Owner')
  }

  return (
    <div className="space-y-6">
      <div className="space-y-1">
        <h1 className="text-2xl font-semibold tracking-tight">Pay with a card</h1>
        {payment.billingEmail && <p className="text-sm text-muted-foreground">The receipt and the invoice go to {payment.billingEmail}.</p>}
      </div>

      {payment.testMode && (
        <div className="space-y-2 rounded-lg border border-warning/50 bg-warning/10 p-4 text-sm">
          <p className="flex items-center gap-2 font-medium"><FlaskConicalIcon className="size-4" /> Test checkout: no money moves</p>
          <ul className="space-y-1">
            {payment.testCards.map((card) => (
              <li key={card.number}>
                <button type="button" onClick={() => fill(card.number)}
                  className="flex w-full items-baseline justify-between gap-3 rounded px-1 py-0.5 text-left hover:bg-warning/15">
                  <span className="font-mono text-xs">{card.number}</span>
                  <span className="text-xs text-muted-foreground">{card.outcome}</span>
                </button>
              </li>
            ))}
          </ul>
        </div>
      )}

      {payment.status === 'FAILED' && payment.failureReason && (
        <div role="alert" className="flex gap-3 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm text-destructive">
          <CircleAlertIcon className="mt-0.5 size-4 shrink-0" />{payment.failureReason}
        </div>
      )}

      <form onSubmit={submit} className="space-y-5">
        <fieldset className="space-y-2">
          <legend className="mb-2 text-sm font-medium">Card</legend>
          <div className="overflow-hidden rounded-lg border border-input shadow-xs focus-within:border-ring focus-within:ring-3 focus-within:ring-ring/50">
            <div className="relative">
              <Input id="card-number" aria-label="Card number" inputMode="numeric" autoComplete="cc-number" placeholder="1234 1234 1234 1234"
                value={number} onChange={(e) => setNumber(groupCard(e.target.value))} required
                className="h-11 rounded-none border-0 font-mono shadow-none focus-visible:ring-0" />
              <span className="absolute top-1/2 right-3 -translate-y-1/2 text-xs font-semibold text-muted-foreground">
                {kind ?? <CreditCardIcon className="size-4" />}
              </span>
            </div>
            <div className="grid grid-cols-2 border-t border-input">
              <Input aria-label="Expiry date" inputMode="numeric" autoComplete="cc-exp" placeholder="MM / YY" value={expiry}
                onChange={(e) => setExpiry(formatExpiry(e.target.value))} required
                className="h-11 rounded-none border-0 font-mono shadow-none focus-visible:ring-0" />
              <Input aria-label="Security code" inputMode="numeric" autoComplete="cc-csc" placeholder="CVC" value={cvc}
                onChange={(e) => setCvc(e.target.value.replace(/\D/g, '').slice(0, 4))} required
                className="h-11 rounded-none border-0 border-l border-input font-mono shadow-none focus-visible:ring-0" />
            </div>
          </div>
        </fieldset>
        <div className="space-y-2">
          <Label htmlFor="card-holder">Name on the card</Label>
          <Input id="card-holder" autoComplete="cc-name" value={holder} onChange={(e) => setHolder(e.target.value)} required className="h-11" />
        </div>
        {pay.error && <ProblemMessage error={pay.error} />}
        <Button type="submit" size="lg" className="h-12 w-full text-base" disabled={pay.isPending}>
          <LockIcon /> {pay.isPending ? 'Paying…' : `Pay ${formatMoney(Number(payment.total), payment.currency)}`}
        </Button>
        <p className="text-center text-xs text-muted-foreground">
          The card number is never stored: only its brand and last four digits, for the invoice.
        </p>
      </form>
      <BankCode payment={payment} />
    </div>
  )
}

/** The second step some cards ask for: a code the bank sends (as 3-D Secure does). */
function BankCode({ payment }: { payment: PaymentView }) {
  const confirm = useConfirmPayment(payment.id)
  const [code, setCode] = useState('')
  return (
    <Dialog open={payment.status === 'REQUIRES_ACTION'}>
      <DialogContent showCloseButton={false} className="sm:max-w-sm">
        <form className="space-y-4" onSubmit={(e) => {
          e.preventDefault()
          confirm.mutate(code, { onError: (err) => toast.error(err.message) })
        }}>
          <DialogHeader>
            <DialogTitle>Confirm with your bank</DialogTitle>
            <DialogDescription>
              Your bank sent a code to confirm this payment of {formatMoney(Number(payment.total), payment.currency)}.
              {payment.testMode && ' With the test card, the code is 123456.'}
            </DialogDescription>
          </DialogHeader>
          <Input autoFocus inputMode="numeric" autoComplete="one-time-code" aria-label="Code" placeholder="000000" value={code}
            onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
            className="h-12 text-center font-mono text-xl tracking-[0.4em]" />
          <Button type="submit" className="w-full" disabled={code.length !== 6 || confirm.isPending}>
            {confirm.isPending ? 'Confirming…' : 'Confirm'}
          </Button>
        </form>
      </DialogContent>
    </Dialog>
  )
}

function Paid({ payment }: { payment: PaymentView }) {
  return (
    <div className="space-y-6 text-center">
      <span className="mx-auto grid size-16 place-items-center rounded-full bg-success/15 text-success animate-in zoom-in-50 duration-500">
        <CheckCircle2Icon className="size-8" />
      </span>
      <div className="space-y-2">
        <h1 className="text-2xl font-semibold tracking-tight">Payment received</h1>
        <p className="text-muted-foreground">
          {formatMoney(Number(payment.total), payment.currency)} paid{payment.card ? ` with ${payment.card}` : ''}. The session's {payment.seats} candidates
          can start when it opens.
        </p>
        <p className="font-mono text-sm text-muted-foreground">{payment.invoiceNumber}</p>
      </div>
      <div className="flex flex-wrap justify-center gap-2">
        <Button variant="outline" onClick={() => downloadInvoice(payment.id, payment.invoiceNumber!).catch((e) => toast.error(e.message))}>
          <DownloadIcon /> Download the invoice
        </Button>
        <Button asChild><Link to={`/sessions/${payment.sessionId}`}>Back to the session</Link></Button>
      </div>
    </div>
  )
}
