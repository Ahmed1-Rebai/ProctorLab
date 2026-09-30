import { CircleAlertIcon } from 'lucide-react'
import { ApiError } from '@proctorlab/api-client'

const FIELD_LABELS: Record<string, string> = {
  title: 'Title',
  description: 'Description',
  durationMinutes: 'Duration',
  securityLevel: 'Security level',
  points: 'Points',
  'content.prompt': 'Question',
  'content.options': 'Options',
  'content.answerKeyValid': 'Correct answer',
  'content.optionIdsUnique': 'Options',
}

/** Shows an API problem (RFC 9457) in plain words, with one line per invalid field. */
export function ProblemMessage({ error }: { error: unknown }) {
  if (!error) return null
  const problem = error instanceof ApiError ? error.problem : undefined
  const message = error instanceof Error ? error.message : 'Something went wrong.'
  return (
    <div role="alert" className="flex gap-3 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm">
      <CircleAlertIcon className="mt-0.5 size-4 shrink-0 text-destructive" />
      <div className="space-y-1">
        <p className="font-medium text-destructive">{problem?.title ?? 'Something went wrong'}</p>
        {problem?.errors?.length ? (
          <ul className="list-disc space-y-0.5 pl-4 text-muted-foreground">
            {problem.errors.map((e) => (
              <li key={e.field + e.message}>
                {(FIELD_LABELS[e.field] ?? e.field.replace(/^content\./, '')) + ': ' + e.message}
              </li>
            ))}
          </ul>
        ) : (
          <p className="text-muted-foreground">{message}</p>
        )}
      </div>
    </div>
  )
}
