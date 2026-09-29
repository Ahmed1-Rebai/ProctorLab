import { cn } from '@/lib/utils'

/** The ProctorLab logo; the light or dark version follows the system colour scheme. */
export function Logo({ className, stacked = false }: { className?: string; stacked?: boolean }) {
  const name = stacked ? 'proctorlab-logo-stacked' : 'proctorlab-logo'
  return (
    <picture>
      <source srcSet={`/${name}-dark.svg`} media="(prefers-color-scheme: dark)" />
      <img src={`/${name}.svg`} alt="ProctorLab" className={cn('block h-8 w-auto', className)} />
    </picture>
  )
}
