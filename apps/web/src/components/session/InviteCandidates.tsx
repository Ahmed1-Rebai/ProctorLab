import { UploadIcon, UserPlusIcon } from 'lucide-react'
import { useRef, useState, type FormEvent } from 'react'
import { toast } from 'sonner'
import type { InviteResult } from '@/api/queries'
import { useCandidateMutations } from '@/api/queries'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import { Label } from '@proctorlab/ui/components/label'
import { Textarea } from '@proctorlab/ui/components/textarea'

function report(result: InviteResult) {
  const parts = [`${result.added.length} invited`]
  if (result.alreadyInvited.length) parts.push(`${result.alreadyInvited.length} already on the list`)
  toast.success(parts.join(', '))
}

/** Invite by typing emails, or import a CSV file (a column named "email", or one email per line). */
export function InviteCandidates({ sessionId }: { sessionId: string }) {
  const { invite, importCsv } = useCandidateMutations(sessionId)
  const [emails, setEmails] = useState('')
  const [invalid, setInvalid] = useState<string[]>([])
  const fileInput = useRef<HTMLInputElement>(null)

  const onResult = (result: InviteResult) => {
    report(result)
    setInvalid(result.invalid)
  }

  function submit(event: FormEvent) {
    event.preventDefault()
    invite.mutate(emails.split('\n'), { onSuccess: (result) => { onResult(result); setEmails('') } })
  }

  return (
    <form onSubmit={submit} className="space-y-3">
      <Label htmlFor="invite-emails" className="text-base font-semibold">Invite candidates</Label>
      <Textarea id="invite-emails" rows={3} value={emails} onChange={(e) => setEmails(e.target.value)}
        placeholder={'amira@university.tn\nsami@university.tn'} />
      <p className="text-xs text-muted-foreground">
        One email per line, or separated by commas. Each candidate receives an email with the session times.
      </p>
      {invalid.length > 0 && (
        <p className="text-sm text-destructive">Not email addresses, skipped: {invalid.join(', ')}</p>
      )}
      <ProblemMessage error={invite.error ?? importCsv.error} />
      <div className="flex flex-wrap gap-2">
        <Button type="submit" disabled={invite.isPending || emails.trim() === ''}>
          <UserPlusIcon /> {invite.isPending ? 'Inviting…' : 'Invite'}
        </Button>
        <Button type="button" variant="outline" disabled={importCsv.isPending} onClick={() => fileInput.current?.click()}>
          <UploadIcon /> {importCsv.isPending ? 'Importing…' : 'Import CSV'}
        </Button>
        <input ref={fileInput} type="file" accept=".csv,text/csv,text/plain" className="hidden" aria-label="CSV file of candidates"
          onChange={(e) => {
            const file = e.target.files?.[0]
            if (file) importCsv.mutate(file, { onSuccess: onResult })
            e.target.value = ''
          }} />
      </div>
    </form>
  )
}
