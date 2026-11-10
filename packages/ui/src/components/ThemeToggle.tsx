import { MoonIcon, SunIcon } from 'lucide-react'
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from './tooltip'
import { useTheme } from '../lib/color-scheme'
import { cn } from '../lib/utils'

export type ThemeToggleProps = {
  /** When true, styling is tuned for the dark navy header or sidebar. */
  onDark?: boolean
  className?: string
  /** Size variant: default (size-9) or sm (size-8). */
  size?: 'default' | 'sm'
}

/**
 * An accessible theme toggle icon button for navbars and headers.
 * Clicking toggles between light and dark; the preference immediately updates
 * the DOM class, persists to localStorage, and syncs across all pages and open tabs.
 */
export function ThemeToggle({ onDark = false, size = 'default', className }: ThemeToggleProps) {
  const { dark, setPreference } = useTheme()

  function toggle() {
    setPreference(dark ? 'light' : 'dark')
  }

  const label = dark ? 'Switch to light theme' : 'Switch to dark theme'

  return (
    <TooltipProvider delayDuration={200}>
      <Tooltip>
        <TooltipTrigger asChild>
          <button
            type="button"
            onClick={toggle}
            aria-label={label}
            title={label}
            className={cn(
              'relative inline-flex items-center justify-center rounded-lg transition-colors focus-visible:outline-2 focus-visible:outline-offset-2',
              size === 'sm' ? 'size-8' : 'size-9',
              onDark
                ? 'text-sidebar-muted hover:bg-sidebar-accent hover:text-sidebar-accent-foreground focus-visible:outline-sidebar-ring'
                : 'text-muted-foreground hover:bg-accent hover:text-foreground focus-visible:outline-ring',
              className,
            )}
          >
            <SunIcon
              className={cn(
                'size-4.5 transition-all duration-300',
                dark ? 'rotate-90 scale-0 opacity-0' : 'rotate-0 scale-100 opacity-100',
              )}
              aria-hidden="true"
            />
            <MoonIcon
              className={cn(
                'absolute size-4.5 transition-all duration-300',
                dark ? 'rotate-0 scale-100 opacity-100' : '-rotate-90 scale-0 opacity-0',
              )}
              aria-hidden="true"
            />
            <span className="sr-only">{label}</span>
          </button>
        </TooltipTrigger>
        <TooltipContent side="bottom" sideOffset={6}>
          <p className="text-xs">{label}</p>
        </TooltipContent>
      </Tooltip>
    </TooltipProvider>
  )
}
