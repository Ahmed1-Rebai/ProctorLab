import { PlusIcon, Trash2Icon } from 'lucide-react'
import { Button } from '@proctorlab/ui/components/button'
import { Input } from '@proctorlab/ui/components/input'
import { Textarea } from '@proctorlab/ui/components/textarea'

type Props = {
  /** What the files are, for the accessible names. */
  label: string
  files: [string, string][]
  /** A path to suggest for a new file. */
  placeholderPath: string
  onChange: (files: [string, string][]) => void
}

/** A list of files to edit: each has a path inside the project and its content. */
export function FileSetEditor({ label, files, placeholderPath, onChange }: Props) {
  const update = (index: number, file: [string, string]) => onChange(files.map((current, i) => (i === index ? file : current)))
  return (
    <div className="space-y-3">
      {files.map(([path, content], index) => (
        <div key={index} className="space-y-2 rounded-lg border p-3">
          <div className="flex items-center gap-2">
            <Input value={path} placeholder={placeholderPath} maxLength={200} spellCheck={false} className="font-mono text-sm"
              aria-label={`${label} ${index + 1}: path`} onChange={(e) => update(index, [e.target.value.trim(), content])} />
            <Button type="button" variant="ghost" size="icon" aria-label={`Remove ${label.toLowerCase()} ${index + 1}`}
              onClick={() => onChange(files.filter((_, i) => i !== index))}>
              <Trash2Icon />
            </Button>
          </div>
          <Textarea value={content} rows={Math.min(16, Math.max(5, content.split('\n').length + 1))} spellCheck={false} maxLength={100_000}
            className="font-mono text-xs" aria-label={`${label} ${index + 1}: content`} onChange={(e) => update(index, [path, e.target.value])} />
        </div>
      ))}
      <Button type="button" variant="outline" size="sm" onClick={() => onChange([...files, ['', '']])}>
        <PlusIcon /> Add a file
      </Button>
    </div>
  )
}
