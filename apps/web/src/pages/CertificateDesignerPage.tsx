import '@fontsource/lato/400.css'
import '@fontsource/lato/700.css'
import '@fontsource/spectral/400.css'
import '@fontsource/spectral/700.css'
import '@fontsource/great-vibes/400.css'
import {
  AlignCenterIcon, AlignLeftIcon, AlignRightIcon, BoldIcon, EyeIcon, ImageUpIcon, LayoutTemplateIcon, QrCodeIcon, SaveIcon,
  Trash2Icon, TypeIcon,
} from 'lucide-react'
import { useEffect, useLayoutEffect, useRef, useState, type PointerEvent as ReactPointerEvent } from 'react'
import { useParams } from 'react-router'
import { toast } from 'sonner'
import {
  openCertificatePreview, useCertificateBackground, useCertificateTemplate, useExam, useSaveCertificateTemplate,
  useUploadCertificateBackground, useUseBuiltInDesign, type CertificateField, type CertificateTemplate,
} from '@/api/queries'
import { PageHeader } from '@/components/PageHeader'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { Textarea } from '@proctorlab/ui/components/textarea'
import { cn } from '@proctorlab/ui/lib/utils'

/** Font sizes are in points on a page this wide (A4 landscape); the server scales them with the page, and so does this canvas. */
const REFERENCE_WIDTH = 842

const FONTS: Record<CertificateField['font'], { label: string; css: string }> = {
  SANS: { label: 'Sans', css: "'Lato', sans-serif" },
  SERIF: { label: 'Serif', css: "'Spectral', serif" },
  SCRIPT: { label: 'Script', css: "'Great Vibes', cursive" },
}

const clamp = (value: number, min = 0, max = 1) => Math.min(max, Math.max(min, value))

/**
 * The certificate designer: the exam's certificate as candidates will receive it, its fields placed by hand on the built-in
 * design or on the teacher's own (an image or a PDF page). What is drawn here is what the server prints.
 */
export function CertificateDesignerPage() {
  const { examId = '' } = useParams()
  const { data: exam } = useExam(examId)
  const { data: template, error, isPending } = useCertificateTemplate(examId)

  if (isPending) return <Skeleton className="h-[32rem] w-full rounded-xl" />
  if (error) return <ProblemMessage error={error} />
  return <Designer key={`${template.background}-${template.pageWidth}-${template.pageHeight}`} examId={examId} examTitle={exam?.title}
    template={template} passingScore={exam?.result.passingScore ?? undefined} certificate={exam?.result.certificate ?? false} />
}

function Designer({ examId, examTitle, template, passingScore, certificate }: {
  examId: string
  examTitle: string | undefined
  template: CertificateTemplate
  passingScore: number | undefined
  certificate: boolean
}) {
  const [fields, setFields] = useState<CertificateField[]>(template.fields)
  const [selectedId, setSelectedId] = useState<string | undefined>(template.fields[0]?.id)
  const [samples, setSamples] = useState(true)
  const [dirty, setDirty] = useState(false)
  const save = useSaveCertificateTemplate(examId)
  const upload = useUploadCertificateBackground(examId)
  const builtIn = useUseBuiltInDesign(examId)
  const background = useCertificateBackground(examId, template.background)
  const fileInput = useRef<HTMLInputElement>(null)
  const selected = fields.find((f) => f.id === selectedId)

  // Closing or reloading the tab with unsaved changes asks first.
  useEffect(() => {
    if (!dirty) return
    const warn = (e: BeforeUnloadEvent) => e.preventDefault()
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [dirty])

  function change(id: string, patch: Partial<CertificateField>) {
    setFields((all) => all.map((f) => (f.id === id ? { ...f, ...patch } : f)))
    setDirty(true)
  }

  function add(type: CertificateField['type']) {
    const id = `${type === 'QR' ? 'qr' : 'text'}-${Math.random().toString(36).slice(2, 7)}`
    const field: CertificateField = type === 'QR'
      ? { id, type, text: null, x: 0.45, y: 0.4, width: 0.1, fontSize: 10, font: 'SANS', bold: false, color: '#11234A', align: 'LEFT', letterSpacing: 0 }
      : { id, type, text: 'New text', x: 0.35, y: 0.45, width: 0.3, fontSize: 14, font: 'SANS', bold: false, color: '#11234A', align: 'CENTER', letterSpacing: 0 }
    setFields((all) => [...all, field])
    setSelectedId(id)
    setDirty(true)
  }

  function remove(id: string) {
    setFields((all) => all.filter((f) => f.id !== id))
    setSelectedId(undefined)
    setDirty(true)
  }

  async function saveNow() {
    const saved = await save.mutateAsync(fields)
    setDirty(false)
    return saved
  }

  const values = Object.fromEntries(template.placeholders.map((p) => [p.key.toLowerCase(), p.sample]))
  const busy = save.isPending || upload.isPending || builtIn.isPending

  return (
    <div className="space-y-6">
      <PageHeader
        back={{ to: `/exams/${examId}`, label: examTitle ?? 'Exam' }}
        title="Certificate"
        description={certificate && passingScore
          ? `Candidates who score ${passingScore}% or more receive it as a PDF, with a link anyone can use to check it.`
          : 'Turn on certificates in the exam details (a passing score, and "Give a certificate") for candidates to receive it.'}
        actions={<>
          <Button variant="outline" disabled={busy} onClick={async () => {
            try {
              if (dirty) await saveNow()
              await openCertificatePreview(examId)
            } catch (e) {
              toast.error(e instanceof Error ? e.message : 'The preview failed.')
            }
          }}><EyeIcon /> Preview PDF</Button>
          <Button disabled={busy || !dirty} onClick={() => saveNow().then(() => toast.success('Certificate saved'), (e) => toast.error(e.message))}>
            <SaveIcon /> {save.isPending ? 'Saving…' : dirty ? 'Save' : 'Saved'}
          </Button>
        </>}
      />

      <div className="grid gap-6 xl:grid-cols-[minmax(0,1fr)_22rem]">
        <section className="space-y-3" aria-label="Certificate">
          <div className="flex flex-wrap items-center justify-between gap-3 text-sm text-muted-foreground">
            <p>Drag a field to move it, its right edge to widen it; arrow keys nudge the selected one.</p>
            <label className="inline-flex items-center gap-2">
              <input type="checkbox" checked={samples} onChange={(e) => setSamples(e.target.checked)} className="size-4 accent-primary" />
              Show sample values
            </label>
          </div>
          <Canvas template={template} fields={fields} backgroundUrl={background.data} selectedId={selectedId}
            onSelect={setSelectedId} onChange={change} values={samples ? values : undefined} />
          {background.error && <ProblemMessage error={background.error} />}
        </section>

        <aside className="space-y-4">
          <div className="space-y-3 rounded-xl border bg-card p-4 shadow-sheet">
            <h2 className="text-sm font-semibold">Design</h2>
            <p className="text-xs text-muted-foreground">
              {template.background === 'BUILT_IN' ? 'The ProctorLab design.' : `Your design (${template.background === 'application/pdf' ? 'PDF' : 'image'}).`}
              {' '}Make your own in Canva, PowerPoint or Word, export it as PNG, JPG or PDF, and place the fields on it here.
            </p>
            <input ref={fileInput} type="file" accept="image/png,image/jpeg,application/pdf" className="sr-only" tabIndex={-1}
              onChange={(e) => {
                const file = e.target.files?.[0]
                e.target.value = ''
                if (file) upload.mutate(file, { onSuccess: () => toast.success('Design uploaded'), onError: (err) => toast.error(err.message) })
              }} />
            <div className="flex flex-wrap gap-2">
              <Button size="sm" variant="outline" disabled={busy} onClick={() => fileInput.current?.click()}>
                <ImageUpIcon /> {upload.isPending ? 'Uploading…' : 'Upload a design'}
              </Button>
              {template.background !== 'BUILT_IN' && (
                <Button size="sm" variant="ghost" disabled={busy}
                  onClick={() => builtIn.mutate(undefined, { onSuccess: () => toast.success('Back to the ProctorLab design') })}>
                  <LayoutTemplateIcon /> Use the ProctorLab design
                </Button>
              )}
            </div>
            {dirty && (upload.isPending || builtIn.isPending) && <p className="text-xs text-warning">Unsaved field changes are replaced.</p>}
          </div>

          <div className="space-y-3 rounded-xl border bg-card p-4 shadow-sheet">
            <div className="flex items-center justify-between gap-2">
              <h2 className="text-sm font-semibold">Fields</h2>
              <div className="flex gap-1">
                <Button size="xs" variant="outline" onClick={() => add('TEXT')}><TypeIcon /> Text</Button>
                <Button size="xs" variant="outline" onClick={() => add('QR')}><QrCodeIcon /> QR code</Button>
              </div>
            </div>
            <ul className="max-h-48 space-y-1 overflow-y-auto text-sm" aria-label="Fields">
              {fields.map((f) => (
                <li key={f.id}>
                  <button type="button" onClick={() => setSelectedId(f.id)} aria-current={f.id === selectedId}
                    className={cn('flex w-full items-center gap-2 truncate rounded-md px-2 py-1.5 text-left',
                      f.id === selectedId ? 'bg-primary/10 font-medium text-primary' : 'hover:bg-muted')}>
                    {f.type === 'QR' ? <QrCodeIcon className="size-3.5 shrink-0" /> : <TypeIcon className="size-3.5 shrink-0" />}
                    <span className="truncate">{f.type === 'QR' ? 'QR code to the verification page' : f.text || 'Empty text'}</span>
                  </button>
                </li>
              ))}
            </ul>
          </div>

          {selected && (
            <FieldSettings key={selected.id} field={selected} placeholders={template.placeholders}
              onChange={(patch) => change(selected.id, patch)} onRemove={() => remove(selected.id)} />
          )}
          {save.error && <ProblemMessage error={save.error} />}
        </aside>
      </div>
    </div>
  )
}

/** The page at its proportions, the background, and the fields over it; a field is moved by dragging and widened by its edge. */
function Canvas({ template, fields, backgroundUrl, selectedId, onSelect, onChange, values }: {
  template: CertificateTemplate
  fields: CertificateField[]
  backgroundUrl: string | undefined
  selectedId: string | undefined
  onSelect: (id: string | undefined) => void
  onChange: (id: string, patch: Partial<CertificateField>) => void
  values: Record<string, string> | undefined
}) {
  const box = useRef<HTMLDivElement>(null)
  const [width, setWidth] = useState(800)
  useLayoutEffect(() => {
    const element = box.current
    if (!element) return
    const observer = new ResizeObserver(([entry]) => setWidth(entry.contentRect.width))
    observer.observe(element)
    return () => observer.disconnect()
  }, [])
  const height = (width * template.pageHeight) / template.pageWidth
  const px = width / REFERENCE_WIDTH

  function drag(event: ReactPointerEvent, field: CertificateField, mode: 'move' | 'resize') {
    event.preventDefault()
    event.stopPropagation()
    onSelect(field.id)
    const startX = event.clientX
    const startY = event.clientY
    const target = event.currentTarget as HTMLElement
    target.setPointerCapture(event.pointerId)
    const move = (e: PointerEvent) => {
      const dx = (e.clientX - startX) / width
      const dy = (e.clientY - startY) / height
      if (mode === 'move') onChange(field.id, { x: clamp(field.x + dx, 0, 1 - Math.min(field.width, 0.98)), y: clamp(field.y + dy) })
      else onChange(field.id, { width: clamp(field.width + dx, 0.02, 1 - field.x) })
    }
    const up = () => {
      target.removeEventListener('pointermove', move)
      target.removeEventListener('pointerup', up)
    }
    target.addEventListener('pointermove', move)
    target.addEventListener('pointerup', up)
  }

  function nudge(event: React.KeyboardEvent) {
    const field = fields.find((f) => f.id === selectedId)
    if (!field) return
    const step = event.shiftKey ? 0.02 : 0.004
    const moves: Record<string, Partial<CertificateField>> = {
      ArrowLeft: { x: clamp(field.x - step) }, ArrowRight: { x: clamp(field.x + step, 0, 1 - field.width) },
      ArrowUp: { y: clamp(field.y - step) }, ArrowDown: { y: clamp(field.y + step) },
    }
    if (moves[event.key]) {
      event.preventDefault()
      onChange(field.id, moves[event.key])
    }
  }

  const fill = (text: string) => values
    ? text.replace(/\{\{\s*([A-Za-z]+)\s*}}/g, (all, key: string) => values[key.toLowerCase()] ?? all)
    : text

  return (
    <div ref={box} tabIndex={0} onKeyDown={nudge} onPointerDown={() => onSelect(undefined)}
      className="relative w-full overflow-hidden rounded-lg bg-white shadow-[0_1px_2px_rgb(13_24_56/0.12),0_8px_32px_-8px_rgb(13_24_56/0.25)] outline-none ring-offset-2 focus-visible:ring-2 focus-visible:ring-ring"
      style={{ height }} aria-label="Certificate canvas: arrow keys move the selected field">
      {backgroundUrl ? <img src={backgroundUrl} alt="" draggable={false} className="pointer-events-none absolute inset-0 size-full select-none" />
        : <Skeleton className="absolute inset-0 rounded-none" />}
      {fields.map((field) => {
        const selected = field.id === selectedId
        const style = { left: field.x * width, top: field.y * height, width: field.width * width }
        if (field.type === 'QR') {
          return (
            <div key={field.id} data-field={field.id} onPointerDown={(e) => drag(e, field, 'move')} style={{ ...style, height: field.width * width }}
              className={cn('absolute grid cursor-move place-items-center bg-white outline-offset-2', selected ? 'outline-2 outline-primary' : 'hover:outline hover:outline-primary/50')}>
              <QrCodeIcon className="size-3/4" style={{ color: field.color }} strokeWidth={1.25} />
              {selected && <Handle onPointerDown={(e) => drag(e, field, 'resize')} />}
            </div>
          )
        }
        return (
          <div key={field.id} data-field={field.id} onPointerDown={(e) => drag(e, field, 'move')} style={{
            ...style,
            fontFamily: FONTS[field.font].css,
            fontWeight: field.bold && field.font !== 'SCRIPT' ? 700 : 400,
            fontSize: field.fontSize * px,
            lineHeight: 1.25,
            letterSpacing: `${field.letterSpacing}em`,
            color: field.color,
            textAlign: field.align.toLowerCase() as 'left' | 'center' | 'right',
            fontVariantLigatures: 'none',
          }}
            className={cn('absolute cursor-move whitespace-pre-wrap outline-offset-2 select-none',
              selected ? 'outline-2 outline-primary' : 'hover:outline hover:outline-primary/50')}>
            {fill(field.text ?? '') || ' '}
            {selected && <Handle onPointerDown={(e) => drag(e, field, 'resize')} />}
          </div>
        )
      })}
    </div>
  )
}

function Handle({ onPointerDown }: { onPointerDown: (e: ReactPointerEvent) => void }) {
  return (
    <span onPointerDown={onPointerDown} aria-hidden="true"
      className="absolute top-1/2 -right-1.5 h-6 w-3 -translate-y-1/2 cursor-ew-resize rounded-full border-2 border-white bg-primary shadow" />
  )
}

/** The selected field: its text with the placeholders to insert, its font, size, colour and alignment. */
function FieldSettings({ field, placeholders, onChange, onRemove }: {
  field: CertificateField
  placeholders: CertificateTemplate['placeholders']
  onChange: (patch: Partial<CertificateField>) => void
  onRemove: () => void
}) {
  const textArea = useRef<HTMLTextAreaElement>(null)

  function insert(key: string) {
    const area = textArea.current
    const text = field.text ?? ''
    const at = area?.selectionStart ?? text.length
    const end = area?.selectionEnd ?? at
    const token = `{{${key}}}`
    onChange({ text: text.slice(0, at) + token + text.slice(end) })
    requestAnimationFrame(() => {
      area?.focus()
      area?.setSelectionRange(at + token.length, at + token.length)
    })
  }

  return (
    <div className="space-y-4 rounded-xl border bg-card p-4 shadow-sheet">
      <div className="flex items-center justify-between">
        <h2 className="text-sm font-semibold">{field.type === 'QR' ? 'QR code' : 'Text'}</h2>
        <Button size="xs" variant="ghost" className="text-destructive hover:text-destructive" onClick={onRemove}><Trash2Icon /> Remove</Button>
      </div>

      {field.type === 'QR' ? (
        <p className="text-xs text-muted-foreground">Opens the certificate's verification page: anyone can scan it to check the certificate is genuine.</p>
      ) : (
        <>
          <div className="space-y-2">
            <Label htmlFor="field-text">Text</Label>
            <Textarea id="field-text" ref={textArea} rows={3} value={field.text ?? ''} maxLength={600}
              onChange={(e) => onChange({ text: e.target.value })} />
            <div className="flex flex-wrap gap-1" aria-label="Insert a placeholder">
              {placeholders.filter((p) => p.key !== 'studentName').map((p) => (
                <button key={p.key} type="button" title={`${p.label}, e.g. ${p.sample}`} onClick={() => insert(p.key)}
                  className="rounded-md border bg-muted/50 px-1.5 py-0.5 font-mono text-[0.6875rem] text-muted-foreground hover:border-primary hover:text-primary">
                  {p.key}
                </button>
              ))}
            </div>
          </div>
          <div className="grid grid-cols-3 gap-1 rounded-lg bg-muted p-1" role="radiogroup" aria-label="Font">
            {(Object.keys(FONTS) as CertificateField['font'][]).map((font) => (
              <button key={font} type="button" role="radio" aria-checked={field.font === font} onClick={() => onChange({ font })}
                style={{ fontFamily: FONTS[font].css }}
                className={cn('rounded-md py-1 text-sm', field.font === font ? 'bg-card shadow-sm' : 'text-muted-foreground')}>
                {FONTS[font].label}
              </button>
            ))}
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1.5">
              <Label htmlFor="field-size">Size (pt)</Label>
              <Input id="field-size" type="number" min={4} max={160} step={0.5} value={field.fontSize}
                onChange={(e) => onChange({ fontSize: clamp(Number(e.target.value) || 4, 4, 160) })} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="field-spacing">Letter spacing</Label>
              <Input id="field-spacing" type="number" min={0} max={1} step={0.02} value={field.letterSpacing}
                onChange={(e) => onChange({ letterSpacing: clamp(Number(e.target.value) || 0) })} />
            </div>
          </div>
          <div className="flex items-center gap-2">
            <Button size="icon-sm" variant={field.bold ? 'default' : 'outline'} aria-pressed={field.bold} aria-label="Bold"
              disabled={field.font === 'SCRIPT'} onClick={() => onChange({ bold: !field.bold })}><BoldIcon /></Button>
            <div className="flex rounded-md border" role="radiogroup" aria-label="Alignment">
              {([['LEFT', AlignLeftIcon], ['CENTER', AlignCenterIcon], ['RIGHT', AlignRightIcon]] as const).map(([align, Icon]) => (
                <button key={align} type="button" role="radio" aria-checked={field.align === align} aria-label={align.toLowerCase()}
                  onClick={() => onChange({ align })}
                  className={cn('grid size-7 place-items-center', field.align === align ? 'bg-primary/10 text-primary' : 'text-muted-foreground')}>
                  <Icon className="size-3.5" />
                </button>
              ))}
            </div>
          </div>
        </>
      )}

      <div className="flex items-center gap-3">
        <Label htmlFor="field-color">Colour</Label>
        <input id="field-color" type="color" value={field.color} onChange={(e) => onChange({ color: e.target.value })}
          className="h-8 w-12 cursor-pointer rounded border bg-transparent" />
        <span className="font-mono text-xs text-muted-foreground uppercase">{field.color}</span>
      </div>
      <p className="text-xs text-muted-foreground tabular-nums">
        Position {Math.round(field.x * 100)}%, {Math.round(field.y * 100)}%, width {Math.round(field.width * 100)}% of the page.
      </p>
    </div>
  )
}

