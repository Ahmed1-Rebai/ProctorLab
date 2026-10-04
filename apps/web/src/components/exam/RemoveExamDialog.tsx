import { toast } from 'sonner'
import { useRemoveExam } from '@/api/queries'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@proctorlab/ui/components/alert-dialog'

type Props = {
  exam: { id: string; title: string; sessionCount?: number }
  open: boolean
  onOpenChange: (open: boolean) => void
  onRemoved?: (outcome: 'DELETED' | 'ARCHIVED') => void
}

/**
 * Removes an exam. Without results it is deleted with its unused sessions; once candidates have taken it, the server
 * archives it instead, so their answers, flags and grades are never lost. The dialog says both before, and which after.
 */
export function RemoveExamDialog({ exam, open, onOpenChange, onRemoved }: Props) {
  const remove = useRemoveExam()
  const sessions = exam.sessionCount ?? 0
  return (
    <AlertDialog open={open} onOpenChange={onOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Remove “{exam.title}”?</AlertDialogTitle>
          <AlertDialogDescription asChild>
            <div className="space-y-2">
              {sessions === 0 ? (
                <p>The exam and its questions are deleted. This cannot be undone.</p>
              ) : (
                <>
                  <p>
                    If no candidate has started it, the exam is deleted with its {sessions === 1 ? 'session' : `${sessions} sessions`}.
                  </p>
                  <p>
                    If candidates have taken it, it is archived instead: it leaves this list, and their answers, flags and grades are kept.
                    You can restore it from Archived.
                  </p>
                </>
              )}
            </div>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel>Keep it</AlertDialogCancel>
          <AlertDialogAction
            variant="destructive"
            disabled={remove.isPending}
            onClick={() => remove.mutate(exam.id, {
              onSuccess: ({ outcome }) => {
                toast.success(outcome === 'DELETED' ? 'Exam deleted' : 'Exam archived. Its results are kept.')
                onRemoved?.(outcome)
              },
              onError: (error) => toast.error(error.message),
            })}
          >
            Remove exam
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
