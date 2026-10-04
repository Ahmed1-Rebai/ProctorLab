import { useTheme } from '@proctorlab/ui/lib/color-scheme'
import { cn } from '@proctorlab/ui/lib/utils'
import logoDark from '../assets/proctorlab-logo-dark.svg'
import logoStackedDark from '../assets/proctorlab-logo-stacked-dark.svg'
import logoStacked from '../assets/proctorlab-logo-stacked.svg'
import logo from '../assets/proctorlab-logo.svg'
import markDark from '../assets/proctorlab-mark-dark.svg'
import mark from '../assets/proctorlab-mark.svg'

type Props = {
  className?: string
  /** The logo stacked above the name (sign-in), the full logo, or only the mark (a narrow sidebar). */
  variant?: 'logo' | 'stacked' | 'mark'
  /** On a surface that is dark in both themes (the sidebar), always the light-on-dark version. */
  onDark?: boolean
  /** @deprecated use variant="stacked" */
  stacked?: boolean
}

/** The ProctorLab logo, in the version that reads on the current theme (or on a dark surface). */
export function Logo({ className, variant, onDark = false, stacked = false }: Props) {
  const { dark } = useTheme()
  const kind = variant ?? (stacked ? 'stacked' : 'logo')
  const darkVersion = onDark || dark
  const src = {
    logo: darkVersion ? logoDark : logo,
    stacked: darkVersion ? logoStackedDark : logoStacked,
    mark: darkVersion ? markDark : mark,
  }[kind]
  return <img src={src} alt="ProctorLab" className={cn('block h-8 w-auto', className)} />
}
