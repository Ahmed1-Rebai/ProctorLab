import { attemptKeys } from '@proctorlab/api-client'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@proctorlab/ui/components/alert-dialog'
import { useQueryClient } from '@tanstack/react-query'
import { BanIcon, MessageSquareIcon, TriangleAlertIcon } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { ProctorMessage } from '../../shared/ipc'

const TITLES = {
  MESSAGE: { title: 'Message from your proctor', icon: <MessageSquareIcon className="size-5 text-primary" /> },
  WARNING: { title: 'Warning from your proctor', icon: <TriangleAlertIcon className="size-5 text-destructive" /> },
  TERMINATED: { title: 'Your exam was ended', icon: <BanIcon className="size-5 text-destructive" /> },
}

/** Shows the proctor's messages one at a time; the candidate acknowledges each. */
export function ProctorMessages({ attemptId }: { attemptId: string }) {
  const queryClient = useQueryClient()
  const [queue, setQueue] = useState<ProctorMessage[]>([])

  useEffect(() => window.proctorlab.onProctorMessage((message) => {
    if (message.attemptId !== attemptId) return
    setQueue((current) => (current.some((m) => m.id === message.id) ? current : [...current, message]))
    // The attempt is over: show its final screen.
    if (message.kind === 'TERMINATED') void queryClient.invalidateQueries({ queryKey: attemptKeys.attempt(attemptId) })
  }), [attemptId, queryClient])

  const message = queue[0]
  if (!message) return null
  const { title, icon } = TITLES[message.kind]
  return (
    <AlertDialog open>
      <AlertDialogContent data-proctor-message={message.kind}>
        <AlertDialogHeader>
          <AlertDialogTitle className="flex items-center gap-2">{icon} {title}</AlertDialogTitle>
          <AlertDialogDescription className="text-base whitespace-pre-line text-foreground">{message.text}</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogAction onClick={() => setQueue((current) => current.slice(1))}>I understand</AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
