import { createApiClient, unwrap, type Schemas } from '@proctorlab/api-client'
import { CheckIcon, MinusIcon, PlusIcon } from 'lucide-react'
import { useEffect, useState } from 'react'
import { formatMoney, QuoteSummary, type Quote } from '@/components/billing/QuoteSummary'
import { Logo } from '@proctorlab/ui/brand/Logo'
import { Button } from '@proctorlab/ui/components/button'
import { Input } from '@proctorlab/ui/components/input'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { ThemeToggle } from '@proctorlab/ui/components/ThemeToggle'
import { formatDuration } from '@proctorlab/ui/lib/format'
import { cn } from '@proctorlab/ui/lib/utils'

type PriceList = Schemas['PriceListView']

/** Public: no sign-in to see the prices. */
const api = createApiClient({ baseUrl: window.location.origin })

const DURATIONS = [30, 60, 90, 120, 180, 240]

/** What the server prices: from 5 minutes to 10 hours, from 1 to 100 000 candidates. */
const MAX_MINUTES = 600
const MAX_CANDIDATES = 100_000
/** The slider covers the usual sizes; a larger session is typed in. */
const SLIDER_MAX = 500

/**
 * The public pricing page (/pricing): how a session's price is made (the coding environment's measured memory, the time
 * allowed, the candidates), and a calculator that asks the server, so that it shows exactly what will be charged.
 */
export function PricingApp() {
  const [prices, setPrices] = useState<PriceList>()
  const [workload, setWorkload] = useState('JAVA_MAVEN')
  const [duration, setDuration] = useState(120)
  const [customDuration, setCustomDuration] = useState(false)
  const [candidates, setCandidates] = useState(40)
  // The number as typed, so that the field can be empty while someone types; the price uses the last valid one.
  const [typedCandidates, setTypedCandidates] = useState('40')
  const step = prices?.durationStepMinutes ?? 15
  const [secureClient, setSecureClient] = useState(true)
  const [quote, setQuote] = useState<Quote>()

  useEffect(() => {
    void api.GET('/api/pricing').then((r) => setPrices(unwrap(r)))
  }, [])

  // The price, recomputed by the server a moment after each change.
  useEffect(() => {
    const timer = setTimeout(() => {
      void api.POST('/api/pricing/estimate', { body: { workload, durationMinutes: duration, candidates, secureClient } })
        .then((r) => { if (r.response.ok) setQuote(unwrap(r)) })
    }, 150)
    return () => clearTimeout(timer)
  }, [workload, duration, candidates, secureClient])

  function chooseCandidates(value: number) {
    const clamped = Math.min(MAX_CANDIDATES, Math.max(1, Math.round(value)))
    setCandidates(clamped)
    setTypedCandidates(String(clamped))
  }

  return (
    <div className="min-h-svh bg-background">
      <header className="mx-auto flex max-w-6xl items-center justify-between px-6 py-6">
        <a href="/" aria-label="ProctorLab"><Logo className="h-8" /></a>
        <div className="flex items-center gap-2">
          <ThemeToggle />
          <Button asChild variant="ghost"><a href="/?signin=true">Sign in</a></Button>
          <Button asChild><a href="/?signup=true">Create an account</a></Button>
        </div>
      </header>

      <main className="mx-auto max-w-6xl space-y-16 px-6 pb-20">
        <section className="max-w-2xl space-y-4 pt-6">
          <h1 className="text-4xl leading-[1.1] font-semibold tracking-[-0.025em] sm:text-5xl">Pay for the sessions you run.</h1>
          <p className="text-lg text-muted-foreground">
            A session costs what it uses: the memory of its coding environment over the time allowed, for each candidate who sits it.
            No subscription. {prices ? `Your first session is free, up to ${prices.freeCandidates} candidates.` : ''}
          </p>
        </section>

        <section className="grid gap-8 lg:grid-cols-[minmax(0,7fr)_minmax(0,5fr)]" aria-label="Calculator">
          <div className="space-y-8 rounded-2xl border bg-card p-6 shadow-sheet sm:p-8">
            <fieldset className="space-y-3">
              <legend className="text-sm font-semibold">The coding environment</legend>
              {!prices ? <Skeleton className="h-40 w-full" /> : (
                <div className="grid gap-2 sm:grid-cols-2" role="radiogroup">
                  {prices.workloads.map((w) => (
                    <button key={w.id} type="button" role="radio" aria-checked={workload === w.id} onClick={() => setWorkload(w.id)}
                      className={cn('flex items-center justify-between gap-3 rounded-lg border p-3 text-left transition-colors hover:border-primary/50',
                        workload === w.id && 'border-primary bg-primary/5 ring-1 ring-primary/30', w.id === 'NONE' && 'sm:col-span-2')}>
                      <span>
                        <span className="block text-sm font-medium">{w.label}</span>
                        <span className="block text-xs text-muted-foreground">
                          {Number(w.memoryGb) > 0 ? `${Number(w.memoryGb)} GB measured with its language server` : 'Multiple choice, no workspace'}
                        </span>
                      </span>
                      <span className="shrink-0 text-xs text-muted-foreground tabular-nums">{formatMoney(Number(w.perCandidateHour), prices.currency)} / h</span>
                    </button>
                  ))}
                </div>
              )}
            </fieldset>

            <fieldset className="space-y-3">
              <legend className="text-sm font-semibold">Time allowed</legend>
              <div className="flex flex-wrap gap-2" role="radiogroup" aria-label="Time allowed">
                {DURATIONS.map((d) => {
                  const selected = !customDuration && duration === d
                  return (
                    <button key={d} type="button" role="radio" aria-checked={selected} onClick={() => { setCustomDuration(false); setDuration(d) }}
                      className={cn('rounded-full border px-4 py-1.5 text-sm tabular-nums transition-colors',
                        selected ? 'border-primary bg-primary text-primary-foreground' : 'hover:border-primary/50')}>
                      {formatDuration(d)}
                    </button>
                  )
                })}
                <button type="button" role="radio" aria-checked={customDuration} onClick={() => setCustomDuration(true)}
                  className={cn('rounded-full border px-4 py-1.5 text-sm transition-colors',
                    customDuration ? 'border-primary bg-primary text-primary-foreground' : 'border-dashed hover:border-primary/50')}>
                  Custom
                </button>
              </div>
              {customDuration && (
                <div className="flex flex-wrap items-center gap-4 rounded-xl bg-muted/60 p-3">
                  <div className="flex items-center gap-1">
                    <Button type="button" variant="outline" size="icon" aria-label={`${step} minutes less`}
                      disabled={duration <= step} onClick={() => setDuration((d) => Math.max(step, d - step))}>
                      <MinusIcon />
                    </Button>
                    <output aria-live="polite" className="min-w-28 text-center text-lg font-semibold tabular-nums">{formatDuration(duration)}</output>
                    <Button type="button" variant="outline" size="icon" aria-label={`${step} minutes more`}
                      disabled={duration + step > MAX_MINUTES} onClick={() => setDuration((d) => Math.min(MAX_MINUTES, d + step))}>
                      <PlusIcon />
                    </Button>
                  </div>
                  <p className="text-xs text-muted-foreground">In steps of {step} minutes, up to {MAX_MINUTES / 60} hours.</p>
                </div>
              )}
            </fieldset>

            <fieldset className="space-y-3">
              <legend className="flex w-full items-center justify-between gap-4 text-sm font-semibold">
                <label htmlFor="candidates">Candidates</label>
                <Input id="candidates" type="number" inputMode="numeric" min={1} max={MAX_CANDIDATES} value={typedCandidates}
                  onChange={(e) => {
                    setTypedCandidates(e.target.value)
                    const value = Number(e.target.value)
                    if (e.target.value !== '' && Number.isFinite(value) && value >= 1) setCandidates(Math.min(MAX_CANDIDATES, Math.round(value)))
                  }}
                  onBlur={() => chooseCandidates(candidates)}
                  className="h-11 w-32 text-right text-2xl font-semibold tabular-nums md:text-2xl" />
              </legend>
              <input type="range" min={1} max={SLIDER_MAX} value={Math.min(candidates, SLIDER_MAX)} onChange={(e) => chooseCandidates(Number(e.target.value))}
                className="w-full accent-primary" aria-label="Candidates" />
              <p className="text-xs text-muted-foreground">
                {prices?.discounts.map((d) => `${d.percent} % off from ${d.fromCandidates}`).join(', ')}.
                {' '}More than {SLIDER_MAX}? Type the number, up to {MAX_CANDIDATES.toLocaleString('en')}.
              </p>
            </fieldset>

            <label className="flex items-start gap-3">
              <input type="checkbox" checked={secureClient} onChange={(e) => setSecureClient(e.target.checked)} className="mt-1 size-4 accent-primary" />
              <span>
                <span className="block text-sm font-semibold">Secure Client</span>
                <span className="block text-sm text-muted-foreground">
                  Identity and room checked on the candidate's phone, screens and programs checked on their computer.
                </span>
              </span>
            </label>
          </div>

          <aside className="space-y-4 lg:sticky lg:top-6 lg:self-start">
            <div className="rounded-2xl border bg-card p-6 shadow-sheet sm:p-8">
              {quote ? (
                <>
                  <p className="text-sm text-muted-foreground">This session</p>
                  <p className="mt-1 text-4xl font-semibold tracking-tight tabular-nums">{formatMoney(Number(quote.total), quote.currency)}</p>
                  <p className="mt-1 text-sm text-muted-foreground tabular-nums">
                    {formatMoney(Number(quote.total) / quote.candidates, quote.currency)} per candidate, VAT included
                  </p>
                  <QuoteSummary quote={quote} className="mt-6" />
                </>
              ) : <Skeleton className="h-72 w-full" />}
            </div>
            <ul className="space-y-2 px-1 text-sm text-muted-foreground">
              {['You pay before the session opens, for the candidates you invite.', 'An invoice for each payment, VAT included.',
                'Universities with many exams: a yearly contract per student.'].map((text) => (
                <li key={text} className="flex gap-2"><CheckIcon className="mt-0.5 size-4 shrink-0 text-success" />{text}</li>
              ))}
            </ul>
          </aside>
        </section>
      </main>
    </div>
  )
}
