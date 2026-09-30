import { cn } from '@proctorlab/ui/lib/utils'
import logoDark from '../assets/proctorlab-logo-dark.svg'
import logoStackedDark from '../assets/proctorlab-logo-stacked-dark.svg'
import logoStacked from '../assets/proctorlab-logo-stacked.svg'
import logo from '../assets/proctorlab-logo.svg'

/** The ProctorLab logo; the light or dark version follows the system colour scheme. */
export function Logo({ className, stacked = false }: { className?: string; stacked?: boolean }) {
  return (
    <picture>
      <source srcSet={stacked ? logoStackedDark : logoDark} media="(prefers-color-scheme: dark)" />
      <img src={stacked ? logoStacked : logo} alt="ProctorLab" className={cn('block h-8 w-auto', className)} />
    </picture>
  )
}
