import { AwardIcon, DownloadIcon, LinkIcon } from 'lucide-react'
import { toast } from 'sonner'
import { useMyCertificates, type MyCertificate } from '@/api/queries'
import { Button } from '@proctorlab/ui/components/button'

const day = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'long', year: 'numeric' })

/** Copies a certificate's verification link, for a CV or a profile. */
export async function copyVerifyLink(certificate: MyCertificate) {
  try {
    await navigator.clipboard.writeText(certificate.verifyUrl)
    toast.success('Link copied: anyone who opens it can check your certificate.')
  } catch {
    toast.message(certificate.verifyUrl)
  }
}

/** The certificates the candidate earned; nothing when there are none. */
export function MyCertificates() {
  const { data: certificates } = useMyCertificates()
  if (!certificates?.length) return null
  return (
    <section className="space-y-4" aria-labelledby="my-certificates">
      <h2 id="my-certificates" className="text-lg font-semibold tracking-tight">Your certificates</h2>
      <ul className="grid gap-4 md:grid-cols-2">
        {certificates.map((c) => (
          <li key={c.code} className="relative overflow-hidden rounded-xl border bg-card p-5 shadow-sheet">
            <span className="absolute inset-y-0 left-0 w-1.5 bg-sidebar" aria-hidden="true" />
            <div className="flex items-start gap-4">
              <span className="grid size-11 shrink-0 place-items-center rounded-full bg-primary/10 text-primary"><AwardIcon className="size-5" /></span>
              <div className="min-w-0 flex-1 space-y-1">
                <p className="truncate font-semibold">{c.examTitle}</p>
                <p className="text-sm text-muted-foreground">
                  {Number(c.percent)}% (pass mark {c.passingScore}%), {day.format(new Date(c.issuedAt))}
                </p>
                <p className="font-mono text-xs text-muted-foreground">{c.code}</p>
              </div>
            </div>
            <div className="mt-4 flex flex-wrap gap-2">
              <Button asChild size="sm"><a href={c.pdfUrl}><DownloadIcon /> Download PDF</a></Button>
              <Button size="sm" variant="outline" onClick={() => void copyVerifyLink(c)}><LinkIcon /> Copy the link</Button>
            </div>
          </li>
        ))}
      </ul>
    </section>
  )
}
