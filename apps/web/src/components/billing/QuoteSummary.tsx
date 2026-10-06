import type { Schemas } from '@proctorlab/api-client'
import { cn } from '@proctorlab/ui/lib/utils'

export type Quote = Schemas['Quote']

/** 210.387 TND: the millime is the dinar's third decimal. */
export function formatMoney(amount: number, currency = 'TND') {
  return `${new Intl.NumberFormat('en', { minimumFractionDigits: 3, maximumFractionDigits: 3 }).format(amount)} ${currency}`
}

/** A quote's lines (how each is computed), its subtotal, VAT and total. */
export function QuoteSummary({ quote, className, compact = false }: { quote: Quote; className?: string; compact?: boolean }) {
  return (
    <div className={cn('space-y-3 text-sm', className)}>
      <ul className="space-y-2.5">
        {quote.lines.map((line) => (
          <li key={line.label} className="flex items-start justify-between gap-4">
            <span className="min-w-0">
              <span className="block font-medium">{line.label}</span>
              {!compact && <span className="block text-xs text-muted-foreground">{line.detail}</span>}
            </span>
            <span className={cn('shrink-0 tabular-nums', Number(line.amount) < 0 && 'text-success')}>
              {formatMoney(Number(line.amount), quote.currency)}
            </span>
          </li>
        ))}
      </ul>
      <dl className="space-y-1.5 border-t pt-3">
        <div className="flex justify-between text-muted-foreground">
          <dt>Subtotal</dt><dd className="tabular-nums">{formatMoney(Number(quote.subtotal), quote.currency)}</dd>
        </div>
        <div className="flex justify-between text-muted-foreground">
          <dt>VAT {Math.round(Number(quote.vatRate) * 100)}%</dt><dd className="tabular-nums">{formatMoney(Number(quote.vat), quote.currency)}</dd>
        </div>
        <div className="flex justify-between text-base font-semibold">
          <dt>Total</dt><dd className="tabular-nums">{formatMoney(Number(quote.total), quote.currency)}</dd>
        </div>
      </dl>
    </div>
  )
}
