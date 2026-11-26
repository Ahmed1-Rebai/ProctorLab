import { ChevronLeftIcon } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { Trail, type Crumb } from '@/app/trail'

type Props = {
  title: ReactNode
  /** The page's name in the trail, when the title is more than text (it carries a badge). */
  crumb?: string
  description?: ReactNode
  /** Buttons on the right (they wrap below the title on small screens). */
  actions?: ReactNode
  /** The page this one belongs to, e.g. { to: '/exams', label: 'Exams' }. */
  back?: Crumb
  /** The pages above `back`, from the top: a session is under its exam, which is under Exams. */
  above?: Crumb[]
  /** Details under the title (duration, mode, counts). */
  meta?: ReactNode
}

/**
 * The top of every page: where you are, what it is, and what you can do here. Where you are is the trail in the top
 * bar on a large screen, and a link to the page above on a small one.
 */
export function PageHeader({ title, crumb, description, actions, back, above = [], meta }: Props) {
  const current = crumb ?? (typeof title === 'string' ? title : '')
  return (
    <header className="space-y-3">
      {current && <Trail above={back ? [...above, back] : above} current={current} />}
      {back && (
        <Link to={back.to} className="-ml-1 inline-flex items-center gap-0.5 rounded-sm text-sm text-muted-foreground transition-colors hover:text-foreground lg:hidden">
          <ChevronLeftIcon className="size-4" /> {back.label}
        </Link>
      )}
      <div className="flex flex-wrap items-end justify-between gap-x-6 gap-y-4">
        <div className="min-w-0 space-y-1.5">
          <h1 className="type-title">{title}</h1>
          {description && <p className="max-w-prose text-[0.9375rem] text-muted-foreground">{description}</p>}
          {meta && <div className="flex flex-wrap items-center gap-x-5 gap-y-1.5 pt-1 text-sm text-muted-foreground">{meta}</div>}
        </div>
        {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
      </div>
    </header>
  )
}
