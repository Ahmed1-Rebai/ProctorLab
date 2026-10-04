import { ImageOffIcon, Maximize2Icon } from 'lucide-react'
import { Dialog, DialogContent, DialogTitle, DialogTrigger } from '@proctorlab/ui/components/dialog'
import { Skeleton } from '@proctorlab/ui/components/skeleton'

type Props = {
  /** A data: URL, or undefined while it loads. */
  src: string | undefined
  loading: boolean
  failed: boolean
  /** What the picture is, for screen readers and the enlarged view: "Picture for question 3". */
  label: string
}

/** A question's picture: as large as the column allows, and full size in a dialog on click (diagrams need it). */
export function QuestionPicture({ src, loading, failed, label }: Props) {
  if (loading) return <Skeleton className="aspect-video w-full max-w-xl rounded-lg" />
  if (failed || !src) {
    return (
      <p className="flex items-center gap-2 rounded-lg border border-dashed px-3 py-2 text-sm text-muted-foreground">
        <ImageOffIcon className="size-4" /> The picture of this question could not be loaded. Tell your proctor.
      </p>
    )
  }
  return (
    <Dialog>
      <DialogTrigger asChild>
        <button type="button" aria-label={`${label}: enlarge`}
          className="group relative block max-w-xl overflow-hidden rounded-lg border bg-muted/40 focus-visible:outline-2 focus-visible:outline-ring">
          <img src={src} alt={label} className="max-h-80 w-auto object-contain" />
          <span className="absolute right-2 bottom-2 grid size-7 place-items-center rounded-md bg-background/85 text-foreground opacity-0 shadow-sm transition-opacity group-hover:opacity-100 group-focus-visible:opacity-100">
            <Maximize2Icon className="size-3.5" />
          </span>
        </button>
      </DialogTrigger>
      <DialogContent className="max-w-[min(96vw,1200px)] p-3 sm:max-w-[min(96vw,1200px)]">
        <DialogTitle className="sr-only">{label}</DialogTitle>
        <img src={src} alt={label} className="max-h-[85vh] w-full object-contain" />
      </DialogContent>
    </Dialog>
  )
}
