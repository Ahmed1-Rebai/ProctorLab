import {
  BoxesIcon,
  ChevronsUpDownIcon,
  FileTextIcon,
  LayoutDashboardIcon,
  LogOutIcon,
  MenuIcon,
  MonitorIcon,
  MoonIcon,
  PanelLeftCloseIcon,
  PanelLeftOpenIcon,
  SunIcon,
  type LucideIcon, ReceiptTextIcon } from 'lucide-react'
import { useEffect, useState, type ReactElement } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router'
import { useAuth } from 'react-oidc-context'
import { useMe, type Me } from '@/api/queries'
import { Logo } from '@proctorlab/ui/brand/Logo'
import { Button } from '@proctorlab/ui/components/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@proctorlab/ui/components/dropdown-menu'
import { Sheet, SheetContent, SheetTitle } from '@proctorlab/ui/components/sheet'
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from '@proctorlab/ui/components/tooltip'
import { useTheme, type ThemePreference } from '@proctorlab/ui/lib/color-scheme'
import { cn } from '@proctorlab/ui/lib/utils'
import { isStaff, roleLabel } from './roles'

type NavItem = { to: string; label: string; icon: LucideIcon; end?: boolean }

/** What each person can open: teachers prepare exams and environments; candidates and proctors start from their sessions. */
function navigation(me: Me | undefined): NavItem[] {
  if (me && isStaff(me)) {
    return [
      { to: '/', label: 'Overview', icon: LayoutDashboardIcon, end: true },
      { to: '/exams', label: 'Exams', icon: FileTextIcon },
      { to: '/environments', label: 'Environments', icon: BoxesIcon },
      ...(me.organization?.plan === 'PAY_PER_SESSION' ? [{ to: '/billing', label: 'Billing', icon: ReceiptTextIcon }] : []),
    ]
  }
  return [{ to: '/', label: 'My exams', icon: FileTextIcon, end: true }]
}

const COLLAPSED_KEY = 'proctorlab-sidebar-collapsed'

function initialCollapsed() {
  try {
    return localStorage.getItem(COLLAPSED_KEY) === '1'
  } catch {
    return false
  }
}

/** The page frame: the navy sidebar (a rail when collapsed, a drawer on small screens) and the page. */
export function Layout() {
  const { data: me } = useMe()
  const [collapsed, setCollapsed] = useState(initialCollapsed)
  const [drawerOpen, setDrawerOpen] = useState(false)
  const location = useLocation()
  const items = navigation(me)

  // A link followed in the drawer closes it.
  useEffect(() => setDrawerOpen(false), [location.pathname])

  function toggle() {
    setCollapsed((was) => {
      try {
        localStorage.setItem(COLLAPSED_KEY, was ? '0' : '1')
      } catch {
        // storage unavailable: the choice lasts for this page
      }
      return !was
    })
  }

  return (
    <TooltipProvider delayDuration={300}>
      <div className="min-h-svh bg-background lg:flex">
        <a href="#main" className="sr-only z-50 rounded-md bg-primary px-3 py-2 text-primary-foreground focus:not-sr-only focus:fixed focus:top-3 focus:left-3">
          Skip to content
        </a>

        {/* Large screens: a fixed sidebar, full or a rail of icons. */}
        <aside
          className={cn(
            'sticky top-0 hidden h-svh shrink-0 flex-col border-r border-sidebar-border bg-sidebar text-sidebar-foreground transition-[width] duration-200 ease-out lg:flex',
            collapsed ? 'w-[4.5rem]' : 'w-64',
          )}
        >
          <SidebarContents items={items} me={me} collapsed={collapsed} onToggle={toggle} />
        </aside>

        {/* Small screens: a top bar, and the sidebar as a drawer. */}
        <header className="sticky top-0 z-30 flex h-14 items-center gap-3 bg-sidebar px-3 text-sidebar-foreground lg:hidden">
          <Button variant="ghost" size="icon" className="text-sidebar-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground"
            aria-label="Open the menu" onClick={() => setDrawerOpen(true)}>
            <MenuIcon />
          </Button>
          <NavLink to="/" aria-label="ProctorLab home"><Logo onDark className="h-7" /></NavLink>
        </header>
        <Sheet open={drawerOpen} onOpenChange={setDrawerOpen}>
          <SheetContent side="left" className="w-72 border-none bg-sidebar p-0 text-sidebar-foreground" showCloseButton={false}>
            <SheetTitle className="sr-only">Menu</SheetTitle>
            <SidebarContents items={items} me={me} collapsed={false} />
          </SheetContent>
        </Sheet>

        <main id="main" className="min-w-0 flex-1">
          <div className="mx-auto w-full max-w-6xl px-4 py-8 sm:px-8 lg:py-10">
            <Outlet />
          </div>
        </main>
      </div>
    </TooltipProvider>
  )
}

function SidebarContents({ items, me, collapsed, onToggle }: { items: NavItem[]; me: Me | undefined; collapsed: boolean; onToggle?: () => void }) {
  return (
    <div className="flex h-full flex-col">
      <div className={cn('flex h-16 items-center', collapsed ? 'justify-center' : 'px-5')}>
        <NavLink to="/" aria-label="ProctorLab home" className="rounded-md">
          {collapsed ? <Logo variant="mark" onDark className="h-8" /> : <Logo onDark className="h-8" />}
        </NavLink>
      </div>

      <nav aria-label="Main" className="flex-1 space-y-1 px-3 pt-4">
        {items.map((item) => <SidebarLink key={item.to} item={item} collapsed={collapsed} />)}
      </nav>

      <div className="space-y-3 border-t border-sidebar-border p-3">
        <ThemeSwitch collapsed={collapsed} />
        <AccountMenu me={me} collapsed={collapsed} />
        {onToggle && (
          <SidebarTip label={collapsed ? 'Expand the sidebar' : undefined}>
            <button
              type="button"
              onClick={onToggle}
              aria-label={collapsed ? 'Expand the sidebar' : 'Collapse the sidebar'}
              className={cn(
                'flex h-9 w-full items-center gap-3 rounded-md px-3 text-sm text-sidebar-muted transition-colors hover:bg-sidebar-accent hover:text-sidebar-accent-foreground focus-visible:outline-sidebar-ring',
                collapsed && 'justify-center px-0',
              )}
            >
              {collapsed ? <PanelLeftOpenIcon className="size-4" /> : <><PanelLeftCloseIcon className="size-4" /> Collapse</>}
            </button>
          </SidebarTip>
        )}
      </div>
    </div>
  )
}

/** A tooltip only where the label is hidden (the rail). */
function SidebarTip({ label, children }: { label?: string; children: ReactElement }) {
  if (!label) return children
  return (
    <Tooltip>
      <TooltipTrigger asChild>{children}</TooltipTrigger>
      <TooltipContent side="right">{label}</TooltipContent>
    </Tooltip>
  )
}

function SidebarLink({ item, collapsed }: { item: NavItem; collapsed: boolean }) {
  const Icon = item.icon
  return (
    <SidebarTip label={collapsed ? item.label : undefined}>
      <NavLink
        to={item.to}
        end={item.end}
        aria-label={collapsed ? item.label : undefined}
        className={({ isActive }) =>
          cn(
            'group relative flex h-10 items-center gap-3 rounded-md px-3 text-sm font-medium transition-colors focus-visible:outline-sidebar-ring',
            collapsed && 'justify-center px-0',
            isActive
              ? 'bg-sidebar-accent text-sidebar-accent-foreground'
              : 'text-sidebar-foreground hover:bg-sidebar-accent/60 hover:text-sidebar-accent-foreground',
          )
        }
      >
        {({ isActive }) => (
          <>
            {/* The page you are on: a signal-blue notch on the sidebar's edge. */}
            <span aria-hidden className={cn('absolute top-2 bottom-2 -left-3 w-1 rounded-r-full bg-sidebar-primary transition-opacity', isActive ? 'opacity-100' : 'opacity-0')} />
            <Icon className={cn('size-[1.125rem] shrink-0', isActive ? 'text-sidebar-accent-foreground' : 'text-sidebar-muted group-hover:text-sidebar-accent-foreground')} />
            {!collapsed && <span>{item.label}</span>}
          </>
        )}
      </NavLink>
    </SidebarTip>
  )
}

const THEMES: { value: ThemePreference; label: string; icon: LucideIcon }[] = [
  { value: 'light', label: 'Light', icon: SunIcon },
  { value: 'dark', label: 'Dark', icon: MoonIcon },
  { value: 'system', label: 'System', icon: MonitorIcon },
]

/** Light, dark, or as the computer is set: three buttons; in the rail, one button that cycles. */
function ThemeSwitch({ collapsed }: { collapsed: boolean }) {
  const { preference, setPreference } = useTheme()
  if (collapsed) {
    const current = THEMES.find((t) => t.value === preference)!
    const next = THEMES[(THEMES.indexOf(current) + 1) % THEMES.length]
    const Icon = current.icon
    const label = `Theme: ${current.label}. Switch to ${next.label.toLowerCase()}`
    return (
      <SidebarTip label={label}>
        <button
          type="button"
          onClick={() => setPreference(next.value)}
          aria-label={label}
          className="flex h-9 w-full items-center justify-center rounded-md text-sidebar-muted transition-colors hover:bg-sidebar-accent hover:text-sidebar-accent-foreground focus-visible:outline-sidebar-ring"
        >
          <Icon className="size-4" />
        </button>
      </SidebarTip>
    )
  }
  return (
    <div role="radiogroup" aria-label="Theme" className="grid grid-cols-3 gap-1 rounded-lg bg-black/20 p-1">
      {THEMES.map(({ value, label, icon: Icon }) => (
        <button
          key={value}
          type="button"
          role="radio"
          aria-checked={preference === value}
          onClick={() => setPreference(value)}
          className={cn(
            'flex h-8 items-center justify-center gap-1.5 rounded-md text-xs font-medium transition-colors focus-visible:outline-sidebar-ring',
            preference === value ? 'bg-sidebar-accent text-sidebar-accent-foreground shadow-sm' : 'text-sidebar-muted hover:text-sidebar-accent-foreground',
          )}
        >
          <Icon className="size-3.5" /> {label}
        </button>
      ))}
    </div>
  )
}

function AccountMenu({ me, collapsed }: { me: Me | undefined; collapsed: boolean }) {
  const auth = useAuth()
  const name = me?.name ?? me?.username ?? ''
  const initials = name.split(' ').map((part) => part[0]).join('').slice(0, 2).toUpperCase() || '?'
  const role = me ? roleLabel(me) : undefined
  const organization = me?.organization?.name ?? me?.institution

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button
          type="button"
          aria-label={collapsed ? `Account: ${name}` : undefined}
          className={cn(
            'flex w-full items-center gap-3 rounded-md p-2 text-left transition-colors hover:bg-sidebar-accent focus-visible:outline-sidebar-ring data-[state=open]:bg-sidebar-accent',
            collapsed && 'justify-center p-1.5',
          )}
        >
          <span className="grid size-8 shrink-0 place-items-center rounded-full bg-sidebar-primary text-xs font-semibold text-sidebar-primary-foreground">
            {initials}
          </span>
          {!collapsed && (
            <>
              <span className="min-w-0 flex-1">
                <span className="block truncate text-sm font-medium text-sidebar-accent-foreground">{name}</span>
                <span className="block truncate text-xs text-sidebar-muted">
                  {role}{role && organization ? ', ' : ''}{organization}
                </span>
              </span>
              <ChevronsUpDownIcon className="size-4 shrink-0 text-sidebar-muted" />
            </>
          )}
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent side={collapsed ? 'right' : 'top'} align={collapsed ? 'end' : 'start'} className="w-64">
        <DropdownMenuLabel className="space-y-0.5">
          <p className="font-medium">{name}</p>
          <p className="truncate text-xs font-normal text-muted-foreground">{me?.email}</p>
        </DropdownMenuLabel>
        <DropdownMenuSeparator />
        <DropdownMenuItem onSelect={() => auth.signoutRedirect()}>
          <LogOutIcon /> Sign out
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  )
}
