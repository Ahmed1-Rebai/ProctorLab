import '@fontsource/spectral/700.css'
import { createApiClient, unwrap, type Schemas } from '@proctorlab/api-client'
import { DownloadIcon, SearchIcon, ShieldAlertIcon, ShieldCheckIcon } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Logo } from '@proctorlab/ui/brand/Logo'
import { Button } from '@proctorlab/ui/components/button'
import { Input } from '@proctorlab/ui/components/input'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { ThemeToggle } from '@proctorlab/ui/components/ThemeToggle'

type Verification = Schemas['Verification']

/** No sign-in: a certificate's ID is enough to check it. */
const api = createApiClient({ baseUrl: window.location.origin })

const day = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'long', year: 'numeric' })

/**
 * The public page of a certificate (/verify/<ID>), where its QR code leads: what ProctorLab's own records say about it, so
 * that an employer or a school can tell a genuine certificate from an edited PDF.
 */
export function VerifyApp() {
  const initial = decodeURIComponent(window.location.pathname.match(/^\/verify\/([^/]+)/)?.[1] ?? '')
  const [code, setCode] = useState(initial)
  const [state, setState] = useState<{ status: 'idle' | 'loading' | 'missing' | 'error' } | { status: 'found'; certificate: Verification }>(
    { status: initial ? 'loading' : 'idle' })

  async function check(id: string) {
    const clean = id.trim().toUpperCase()
    if (!clean) return
    setState({ status: 'loading' })
    window.history.replaceState(null, '', `/verify/${encodeURIComponent(clean)}`)
    const result = await api.GET('/api/certificates/{code}', { params: { path: { code: clean } } }).catch(() => undefined)
    if (!result) setState({ status: 'error' })
    else if (result.response.status === 404) setState({ status: 'missing' })
    else if (!result.response.ok) setState({ status: 'error' })
    else setState({ status: 'found', certificate: unwrap(result) })
  }

  useEffect(() => {
    // Once, for the ID in the address.
    if (initial) void check(initial)
  }, [])

  return (
    <div className="flex min-h-svh flex-col bg-background">
      <header className="mx-auto flex w-full max-w-2xl items-center justify-between px-4 py-6">
        <a href="/" aria-label="ProctorLab home"><Logo className="h-8" /></a>
        <div className="flex items-center gap-3">
          <span className="text-sm text-muted-foreground hidden sm:inline">Certificate verification</span>
          <ThemeToggle />
        </div>
      </header>
      <main className="mx-auto w-full max-w-2xl flex-1 space-y-6 px-4 pb-12">
        {state.status === 'loading' && <Skeleton className="h-80 w-full rounded-2xl" />}
        {state.status === 'found' && <Found certificate={state.certificate} />}
        {(state.status === 'missing' || state.status === 'error') && (
          <div role="alert" className="flex gap-4 rounded-2xl border border-destructive/30 bg-destructive/5 p-6">
            <ShieldAlertIcon className="size-8 shrink-0 text-destructive" />
            <div className="space-y-1">
              <h1 className="text-lg font-semibold">{state.status === 'missing' ? 'No certificate has this ID' : 'The check could not be made'}</h1>
              <p className="text-sm text-muted-foreground">
                {state.status === 'missing'
                  ? 'ProctorLab never issued a certificate with this ID. Check it against the certificate (it starts with PL-), or ask its holder for the link.'
                  : 'ProctorLab could not be reached. Try again in a moment.'}
              </p>
            </div>
          </div>
        )}
        <form className="space-y-2" onSubmit={(e) => { e.preventDefault(); void check(code) }}>
          <label htmlFor="certificate-id" className="text-sm font-medium">{state.status === 'found' ? 'Check another certificate' : 'Certificate ID'}</label>
          <div className="flex gap-2">
            <Input id="certificate-id" value={code} onChange={(e) => setCode(e.target.value)} placeholder="PL-XXXX-XXXX-XXXX-XXXX"
              autoCapitalize="characters" spellCheck={false} className="font-mono uppercase" />
            <Button type="submit" disabled={!code.trim() || state.status === 'loading'}><SearchIcon /> Check</Button>
          </div>
        </form>
      </main>
    </div>
  )
}

function Found({ certificate: c }: { certificate: Verification }) {
  const details: [string, string][] = [
    ['Issued by', c.institution],
    ...(c.teacherName ? [['Instructor', c.teacherName] as [string, string]] : []),
    ['Issued on', day.format(new Date(c.issuedAt))],
    ['Score', `${Number(c.percent)}%, pass mark ${c.passingScore}%`],
  ]
  return (
    <article className="overflow-hidden rounded-2xl border bg-card shadow-sheet">
      <div className="flex items-center gap-3 bg-sidebar px-6 py-4 text-sidebar-accent-foreground">
        <ShieldCheckIcon className="size-6 text-success" />
        <p className="font-medium">Valid certificate, issued by ProctorLab</p>
      </div>
      <div className="space-y-6 p-6 sm:p-8">
        <div className="space-y-2">
          <p className="text-sm text-muted-foreground">This certifies that</p>
          <h1 className="text-3xl leading-tight font-bold tracking-tight sm:text-4xl" style={{ fontFamily: "'Spectral', serif" }}>{c.candidateName}</h1>
          <p className="text-lg">passed <span className="font-semibold">{c.examTitle}</span></p>
        </div>
        <dl className="grid gap-x-6 gap-y-3 text-sm sm:grid-cols-2">
          {details.map(([term, value]) => (
            <div key={term}>
              <dt className="text-muted-foreground">{term}</dt>
              <dd className="font-medium">{value}</dd>
            </div>
          ))}
          <div className="sm:col-span-2">
            <dt className="text-muted-foreground">Certificate ID</dt>
            <dd className="font-mono font-medium">{c.code}</dd>
          </div>
        </dl>
        <div className="flex flex-wrap items-center justify-between gap-3 border-t pt-5">
          <p className="max-w-sm text-xs text-muted-foreground">
            These details come from ProctorLab's records, not from the PDF: if a copy says otherwise, it was changed.
          </p>
          <Button asChild variant="outline"><a href={c.pdfUrl}><DownloadIcon /> Download the PDF</a></Button>
        </div>
      </div>
    </article>
  )
}
