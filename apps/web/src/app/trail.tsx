import { createContext, Fragment, useContext } from 'react'
import { createPortal } from 'react-dom'
import { Link } from 'react-router'
import {
  Breadcrumb,
  BreadcrumbItem,
  BreadcrumbLink,
  BreadcrumbList,
  BreadcrumbPage,
  BreadcrumbSeparator,
} from '@proctorlab/ui/components/breadcrumb'

export type Crumb = { to: string; label: string }

/** The place in the top bar where the page puts its trail (the layout provides it). */
export const TrailSlot = createContext<HTMLElement | null>(null)

/**
 * Where this page is: the pages above it, then itself. A page declares it (through PageHeader); it is drawn in the
 * layout's top bar. Without a layout (the checkout, the Secure Client) nothing is drawn.
 */
export function Trail({ above, current }: { above: Crumb[]; current: string }) {
  const slot = useContext(TrailSlot)
  if (!slot) return null
  return createPortal(
    <Breadcrumb>
      <BreadcrumbList className="flex-nowrap">
        {above.map((crumb) => (
          <Fragment key={crumb.to}>
            <BreadcrumbItem className="min-w-0">
              <BreadcrumbLink asChild className="truncate"><Link to={crumb.to}>{crumb.label}</Link></BreadcrumbLink>
            </BreadcrumbItem>
            <BreadcrumbSeparator />
          </Fragment>
        ))}
        <BreadcrumbItem className="min-w-0">
          <BreadcrumbPage className="truncate font-medium">{current}</BreadcrumbPage>
        </BreadcrumbItem>
      </BreadcrumbList>
    </Breadcrumb>,
    slot,
  )
}
