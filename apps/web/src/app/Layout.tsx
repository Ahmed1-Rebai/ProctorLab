import { LogOutIcon } from 'lucide-react'
import { NavLink, Outlet } from 'react-router'
import { useAuth } from 'react-oidc-context'
import { useMe } from '@/api/queries'
import { Logo } from '@proctorlab/ui/brand/Logo'
import { Badge } from '@proctorlab/ui/components/badge'
import { Button } from '@proctorlab/ui/components/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@proctorlab/ui/components/dropdown-menu'
import { cn } from '@proctorlab/ui/lib/utils'
import { isStaff } from './roles'

export function Layout() {
  const auth = useAuth()
  const { data: me } = useMe()
  const initials = (me?.name ?? me?.username ?? '?')
    .split(' ')
    .map((part) => part[0])
    .join('')
    .slice(0, 2)
    .toUpperCase()

  return (
    <div className="min-h-svh bg-background">
      <header className="border-b bg-card">
        <div className="mx-auto flex h-16 max-w-6xl items-center gap-8 px-4">
          <NavLink to="/" aria-label="ProctorLab home">
            <Logo />
          </NavLink>
          <nav className="flex gap-1 text-sm">
            {me && isStaff(me) && [['/exams', 'Exams'], ['/environments', 'Environments']].map(([to, label]) => (
              <NavLink
                key={to}
                to={to}
                className={({ isActive }) =>
                  cn('rounded-md px-3 py-2 font-medium text-muted-foreground hover:text-foreground',
                    isActive && 'bg-accent text-foreground')
                }
              >
                {label}
              </NavLink>
            ))}
          </nav>
          <div className="ml-auto">
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <Button variant="ghost" className="h-10 gap-2 px-2">
                  <span className="grid size-8 place-items-center rounded-full bg-primary text-xs font-semibold text-primary-foreground">
                    {initials}
                  </span>
                  <span className="hidden text-sm sm:inline">{me?.name ?? me?.username}</span>
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" className="w-64">
                <DropdownMenuLabel className="space-y-1">
                  <p className="font-medium">{me?.name}</p>
                  <p className="text-xs font-normal text-muted-foreground">{me?.email}</p>
                  <p className="text-xs font-normal text-muted-foreground">{me?.institution}</p>
                  <div className="flex flex-wrap gap-1 pt-1">
                    {me?.roles.map((role) => (
                      <Badge key={role} variant="secondary" className="capitalize">
                        {role}
                      </Badge>
                    ))}
                  </div>
                </DropdownMenuLabel>
                <DropdownMenuSeparator />
                <DropdownMenuItem onSelect={() => auth.signoutRedirect()}>
                  <LogOutIcon /> Sign out
                </DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
          </div>
        </div>
      </header>
      <main className="mx-auto max-w-6xl px-4 py-8">
        <Outlet />
      </main>
    </div>
  )
}
