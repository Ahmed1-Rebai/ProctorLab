import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@proctorlab/ui/components/dialog'
import { DownloadIcon, ExternalLinkIcon, LoaderIcon, MonitorCheckIcon } from 'lucide-react'
import { useState } from 'react'
import { useLaunchTicket, type MySession } from '@/api/queries'

/** Where candidates get the installer; set VITE_SECURE_CLIENT_DOWNLOAD_URL when building the web app. */
const DOWNLOAD_URL = import.meta.env.VITE_SECURE_CLIENT_DOWNLOAD_URL ?? 'https://github.com/Ahmed1-Rebai/ProctorLab/releases'

/**
 * Exams at the Secure Client level are taken in the desktop app. The button asks the API for a
 * single-use launch link (proctorlab://launch?ticket=…) and hands it to the operating system, which
 * opens the Secure Client already signed in for this session.
 */
export function OpenInSecureClient({ session }: { session: MySession }) {
  const launch = useLaunchTicket()
  const [open, setOpen] = useState(false)

  function openClient() {
    setOpen(true)
    launch.mutate(session.sessionId, {
      onSuccess: (ticket) => window.location.assign(ticket.launchUrl),
    })
  }

  const resuming = session.attemptStatus === 'IN_PROGRESS'
  return (
    <>
      <Button size="lg" onClick={openClient}>
        <MonitorCheckIcon /> {resuming ? 'Continue in Secure Client' : 'Open in Secure Client'}
      </Button>
      <Dialog open={open} onOpenChange={(value) => { setOpen(value); if (!value) launch.reset() }}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Opening the ProctorLab Secure Client</DialogTitle>
            <DialogDescription>
              “{session.title}” is taken in the Secure Client, the desktop app that checks your computer before
              and during the exam. If your browser asks, allow it to open ProctorLab.
            </DialogDescription>
          </DialogHeader>
          {launch.isPending && (
            <p className="flex items-center gap-2 text-sm text-muted-foreground"><LoaderIcon className="size-4 animate-spin" /> Preparing your link…</p>
          )}
          <ProblemMessage error={launch.error} />
          <div className="space-y-2 rounded-lg bg-muted p-3 text-sm">
            <p className="font-medium">Nothing opened?</p>
            <p className="text-muted-foreground">
              Install the Secure Client, then open the exam again: each link works once, for one minute.
            </p>
          </div>
          <DialogFooter>
            <Button variant="outline" asChild>
              <a href={DOWNLOAD_URL} target="_blank" rel="noreferrer"><DownloadIcon /> Download the Secure Client</a>
            </Button>
            <Button onClick={openClient} disabled={launch.isPending}><ExternalLinkIcon /> Open again</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  )
}
