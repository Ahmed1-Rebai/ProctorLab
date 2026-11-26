import {
  BoxesIcon,
  BoxIcon,
  FileTextIcon,
  LayoutDashboardIcon,
  LogOutIcon,
  MoonIcon,
  PlusIcon,
  ReceiptTextIcon,
  SearchIcon,
  SunIcon,
} from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { useAuth } from 'react-oidc-context'
import { useEnvironments, useExams, type Me } from '@/api/queries'
import {
  CommandDialog,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
  CommandSeparator,
} from '@proctorlab/ui/components/command'
import { Command } from '@proctorlab/ui/components/command'
import { Kbd } from '@proctorlab/ui/components/kbd'
import { useTheme } from '@proctorlab/ui/lib/color-scheme'
import { isStaff } from './roles'

const isMac = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.platform)

/**
 * Search and go: any exam or environment by name, the pages, and the few actions worth a shortcut. Opened with the
 * button in the top bar, or Ctrl+K (⌘K on a Mac).
 */
export function CommandMenu({ me }: { me: Me | undefined }) {
  const [open, setOpen] = useState(false)
  const navigate = useNavigate()
  const auth = useAuth()
  const { dark, setPreference } = useTheme()
  const staff = me !== undefined && isStaff(me)

  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (event.key.toLowerCase() === 'k' && (event.metaKey || event.ctrlKey)) {
        event.preventDefault()
        setOpen((was) => !was)
      }
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [])

  /** Close first, so the dialog gives the focus back before the page changes. */
  const run = (action: () => void) => () => {
    setOpen(false)
    action()
  }
  const go = (to: string) => run(() => navigate(to))

  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        aria-label="Search"
        aria-keyshortcuts={isMac ? 'Meta+K' : 'Control+K'}
        className="inline-flex h-9 items-center gap-2 rounded-lg border bg-card px-2.5 text-sm text-muted-foreground shadow-xs transition-colors hover:border-input hover:text-foreground sm:w-72"
      >
        <SearchIcon className="size-4 shrink-0" aria-hidden />
        <span className="hidden flex-1 truncate text-left sm:block">{staff ? 'Search exams, environments…' : 'Search…'}</span>
        <Kbd className="hidden sm:inline-flex">{isMac ? '⌘K' : 'Ctrl K'}</Kbd>
      </button>

      <CommandDialog open={open} onOpenChange={setOpen} title="Search" description="Find an exam or an environment, or go to a page." className="sm:max-w-xl">
        <Command>
          <CommandInput placeholder={staff ? 'Search exams, environments and pages' : 'Search'} />
          <CommandList className="max-h-[min(24rem,60vh)]">
            <CommandEmpty>Nothing with that name.</CommandEmpty>
            {staff ? (
              <>
                <CommandGroup heading="Go to">
                  <CommandItem onSelect={go('/')}><LayoutDashboardIcon /> Overview</CommandItem>
                  <CommandItem onSelect={go('/exams')}><FileTextIcon /> Exams</CommandItem>
                  <CommandItem onSelect={go('/environments')}><BoxesIcon /> Environments</CommandItem>
                  {me.organization?.plan === 'PAY_PER_SESSION' && (
                    <CommandItem onSelect={go('/billing')}><ReceiptTextIcon /> Billing</CommandItem>
                  )}
                  <CommandItem onSelect={go('/exams/new')} keywords={['create', 'add']}><PlusIcon /> New exam</CommandItem>
                </CommandGroup>
                {open && <StaffResults go={go} />}
              </>
            ) : (
              <CommandGroup heading="Go to">
                <CommandItem onSelect={go('/')}><FileTextIcon /> My exams</CommandItem>
              </CommandGroup>
            )}
            <CommandSeparator />
            <CommandGroup heading="This browser">
              <CommandItem onSelect={run(() => setPreference(dark ? 'light' : 'dark'))} keywords={['theme', 'dark', 'light', 'appearance']}>
                {dark ? <SunIcon /> : <MoonIcon />} Switch to the {dark ? 'light' : 'dark'} theme
              </CommandItem>
              <CommandItem onSelect={run(() => void auth.signoutRedirect())} keywords={['log out', 'leave']}>
                <LogOutIcon /> Sign out
              </CommandItem>
            </CommandGroup>
          </CommandList>
        </Command>
      </CommandDialog>
    </>
  )
}

/** The organization's exams and environments, loaded when the search opens. */
function StaffResults({ go }: { go: (to: string) => () => void }) {
  const exams = useExams()
  const environments = useEnvironments()
  return (
    <>
      {exams.data && exams.data.length > 0 && (
        <CommandGroup heading="Exams">
          {exams.data.map((exam) => (
            <CommandItem key={exam.id} value={`exam ${exam.title} ${exam.id}`} onSelect={go(`/exams/${exam.id}`)}>
              <FileTextIcon /> <span className="truncate">{exam.title}</span>
            </CommandItem>
          ))}
        </CommandGroup>
      )}
      {environments.data && environments.data.length > 0 && (
        <CommandGroup heading="Environments">
          {environments.data.map((environment) => (
            <CommandItem key={environment.id} value={`environment ${environment.name} ${environment.id}`} onSelect={go(`/environments/${environment.id}`)}>
              <BoxIcon /> <span className="truncate">{environment.name}</span>
            </CommandItem>
          ))}
        </CommandGroup>
      )}
    </>
  )
}
