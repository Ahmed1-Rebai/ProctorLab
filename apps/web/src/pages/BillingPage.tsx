import { DownloadIcon, ReceiptTextIcon } from 'lucide-react'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { downloadInvoice, useBillingOverview } from '@/api/queries'
import { formatMoney } from '@/components/billing/QuoteSummary'
import { formatDateTime } from '@/components/format'
import { PageHeader } from '@/components/PageHeader'
import { EmptyState } from '@proctorlab/ui/components/EmptyState'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Stat, StatRow } from '@proctorlab/ui/components/Stat'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@proctorlab/ui/components/table'

const STATUS: Record<string, { label: string; variant: 'success' | 'warning' | 'outline' | 'destructive' }> = {
  SUCCEEDED: { label: 'Paid', variant: 'success' },
  PENDING: { label: 'Not finished', variant: 'outline' },
  REQUIRES_ACTION: { label: 'Waiting for the bank', variant: 'warning' },
  FAILED: { label: 'Declined', variant: 'destructive' },
}

/** The organization's plan, payments and invoices. */
export function BillingPage() {
  const { data: billing, error, isPending } = useBillingOverview()
  if (isPending) return <Skeleton className="h-64 w-full rounded-xl" />
  if (error) return <ProblemMessage error={error} />
  const contract = billing.plan === 'CONTRACT'
  const paid = billing.payments.filter((p) => p.status === 'SUCCEEDED').reduce((sum, p) => sum + Number(p.total), 0)
  return (
    <div className="space-y-8">
      <PageHeader title="Billing" description={contract
        ? `${billing.organization} is billed under a contract: its sessions are not paid here.`
        : `${billing.organization} pays per session, before it opens. Invoices go to ${billing.billingEmail ?? 'the owner'}.`}
        actions={<Button asChild variant="outline"><a href="/pricing" target="_blank" rel="noreferrer">See the prices</a></Button>} />

      <StatRow>
        <Stat label="Plan" value={<span className="text-xl">{contract ? 'Contract' : 'Pay per session'}</span>} />
        <Stat label="Paid so far" value={formatMoney(paid, billing.currency)} />
        <Stat label="Invoices" value={billing.payments.filter((p) => p.invoiceNumber).length} />
      </StatRow>

      {billing.payments.length === 0 ? (
        <EmptyState icon={ReceiptTextIcon} title="No payments yet">
          Schedule a session and invite its candidates: its page then shows what it costs, and the payment.
        </EmptyState>
      ) : (
        <div className="sheet overflow-hidden">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Date</TableHead>
                <TableHead>Session</TableHead>
                <TableHead className="hidden md:table-cell">Card</TableHead>
                <TableHead>Status</TableHead>
                <TableHead className="text-right">Total</TableHead>
                <TableHead><span className="sr-only">Invoice</span></TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {billing.payments.map((p) => (
                <TableRow key={p.id}>
                  <TableCell className="text-muted-foreground">{formatDateTime(p.paidAt ?? p.createdAt)}</TableCell>
                  <TableCell><Link to={`/sessions/${p.sessionId}`} className="font-medium hover:underline">{p.sessionTitle}</Link></TableCell>
                  <TableCell className="hidden text-muted-foreground md:table-cell">{p.card ?? '—'}</TableCell>
                  <TableCell><Badge variant={(STATUS[p.status] ?? STATUS.PENDING).variant}>{(STATUS[p.status] ?? STATUS.PENDING).label}</Badge></TableCell>
                  <TableCell className="text-right tabular-nums">{formatMoney(Number(p.total), p.currency)}</TableCell>
                  <TableCell className="text-right">
                    {p.invoiceNumber && (
                      <Button variant="ghost" size="sm" onClick={() => downloadInvoice(p.id, p.invoiceNumber!).catch((e) => toast.error(e.message))}>
                        <DownloadIcon /> {p.invoiceNumber}
                      </Button>
                    )}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}
    </div>
  )
}
