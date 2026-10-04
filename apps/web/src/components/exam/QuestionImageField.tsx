import { ImagePlusIcon, LoaderIcon, Trash2Icon } from 'lucide-react'
import { useId, useRef, useState, type DragEvent } from 'react'
import { useExamImage, useUploadExamImage } from '@/api/queries'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import { cn } from '@proctorlab/ui/lib/utils'

const TYPES = ['image/png', 'image/jpeg', 'image/webp', 'image/gif']
const MAX_BYTES = 2 * 1024 * 1024

type Props = { examId: string; imageId: string | null | undefined; onChange: (imageId: string | null) => void }

/** An optional picture for a question: drop or choose a file, see it, replace or remove it. */
export function QuestionImageField({ examId, imageId, onChange }: Props) {
  const upload = useUploadExamImage(examId)
  const current = useExamImage(examId, imageId)
  const input = useRef<HTMLInputElement>(null)
  const id = useId()
  const [dragging, setDragging] = useState(false)
  const [problem, setProblem] = useState<string>()

  function take(file: File | undefined) {
    if (!file) return
    setProblem(undefined)
    if (!TYPES.includes(file.type)) return setProblem('Use a PNG, JPEG, WebP or GIF picture.')
    if (file.size > MAX_BYTES) return setProblem('A picture can be at most 2 MB. Make it smaller and try again.')
    upload.mutate(file, { onSuccess: (image) => onChange(image.id) })
  }

  function drop(event: DragEvent) {
    event.preventDefault()
    setDragging(false)
    take(event.dataTransfer.files[0])
  }

  return (
    <div className="space-y-2">
      <p className="text-sm font-medium" id={`${id}-label`}>
        Picture <span className="font-normal text-muted-foreground">(optional: a diagram, a screenshot, a table)</span>
      </p>
      {imageId ? (
        <div className="flex flex-wrap items-start gap-4">
          <div className="overflow-hidden rounded-lg border bg-muted/40">
            {current.data
              ? <img src={current.data} alt="Picture of this question" className="max-h-48 w-auto object-contain" />
              : <div className="grid h-32 w-48 place-items-center text-muted-foreground"><LoaderIcon className="size-5 animate-spin" /></div>}
          </div>
          <div className="flex flex-col gap-2">
            <Button type="button" variant="outline" size="sm" onClick={() => input.current?.click()} disabled={upload.isPending}>
              <ImagePlusIcon /> Replace
            </Button>
            <Button type="button" variant="ghost" size="sm" className="text-destructive" onClick={() => onChange(null)}>
              <Trash2Icon /> Remove picture
            </Button>
          </div>
        </div>
      ) : (
        <button
          type="button"
          aria-labelledby={`${id}-label`}
          onClick={() => input.current?.click()}
          onDragOver={(e) => { e.preventDefault(); setDragging(true) }}
          onDragLeave={() => setDragging(false)}
          onDrop={drop}
          disabled={upload.isPending}
          className={cn(
            'flex w-full items-center gap-3 rounded-lg border border-dashed px-4 py-4 text-left text-sm text-muted-foreground transition-colors hover:border-primary/50 hover:bg-accent/40',
            dragging && 'border-primary bg-accent/60',
          )}
        >
          <span className="grid size-9 shrink-0 place-items-center rounded-md bg-accent text-primary">
            {upload.isPending ? <LoaderIcon className="size-4 animate-spin" /> : <ImagePlusIcon className="size-4" />}
          </span>
          <span>
            <span className="font-medium text-foreground">{upload.isPending ? 'Uploading…' : 'Add a picture'}</span>
            <span className="block text-xs">Drop a file here or choose one. PNG, JPEG, WebP or GIF, up to 2 MB.</span>
          </span>
        </button>
      )}
      <input ref={input} type="file" accept={TYPES.join(',')} className="sr-only" tabIndex={-1} aria-hidden
        onChange={(e) => { take(e.target.files?.[0]); e.target.value = '' }} />
      {problem && <p className="text-sm text-destructive">{problem}</p>}
      <ProblemMessage error={upload.error} />
    </div>
  )
}
