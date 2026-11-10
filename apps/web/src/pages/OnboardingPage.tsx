import { useQueryClient } from '@tanstack/react-query'
import { ArrowRightIcon, BadgeCheckIcon, BriefcaseIcon, GraduationCapIcon, LogOutIcon, PresentationIcon, type LucideIcon } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useAuth } from 'react-oidc-context'
import { toast } from 'sonner'
import { useCreateOrganization, useJoinAsCandidate, useOnboarding, type Me, type OnboardingState } from '@/api/queries'
import { WORDING, type OrganizationType } from '@/app/roles'
import { Logo } from '@proctorlab/ui/brand/Logo'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import { Input } from '@proctorlab/ui/components/input'
import { Label } from '@proctorlab/ui/components/label'
import { Skeleton } from '@proctorlab/ui/components/skeleton'
import { ThemeToggle } from '@proctorlab/ui/components/ThemeToggle'
import { cn } from '@proctorlab/ui/lib/utils'

const TYPES: { type: OrganizationType; icon: LucideIcon; title: string; text: string; nameLabel: string; placeholder: string }[] = [
  { type: 'UNIVERSITY', icon: GraduationCapIcon, title: 'School or university', text: 'Teachers run exams for their classes; students sit them.',
    nameLabel: 'School or university', placeholder: 'Faculty of Sciences of Tunis' },
  { type: 'COMPANY', icon: BriefcaseIcon, title: 'Company, for hiring', text: 'Recruiters test developers on real projects before they hire.',
    nameLabel: 'Company', placeholder: 'Acme Software' },
  { type: 'CERTIFICATION', icon: BadgeCheckIcon, title: 'Certification or training centre', text: 'Examiners certify candidates, with certificates anyone can check.',
    nameLabel: 'Centre', placeholder: 'Carthage Certification Centre' },
  { type: 'TRAINER', icon: PresentationIcon, title: 'Independent trainer', text: 'You train people and assess them yourself.',
    nameLabel: 'Your name or your brand', placeholder: 'Sami Trabelsi Training' },
]

const COUNTRIES: [string, string][] = [
  ['TN', 'Tunisia'], ['DZ', 'Algeria'], ['MA', 'Morocco'], ['LY', 'Libya'], ['EG', 'Egypt'], ['FR', 'France'], ['BE', 'Belgium'],
  ['CH', 'Switzerland'], ['DE', 'Germany'], ['GB', 'United Kingdom'], ['CA', 'Canada'], ['US', 'United States'],
]

/**
 * A new account's first step: join the organization that invited its email to an exam, or create its own organization and
 * own it. Then the token is refreshed, so that it carries the organization and the roles.
 */
export function OnboardingPage({ me }: { me: Me }) {
  const auth = useAuth()
  const { data: state, error, isPending } = useOnboarding()

  return (
    <div className="min-h-svh bg-background">
      <header className="mx-auto flex max-w-3xl items-center justify-between px-6 py-6">
        <a href="/" aria-label="ProctorLab home"><Logo className="h-8" /></a>
        <div className="flex items-center gap-2">
          <ThemeToggle />
          <Button variant="ghost" size="sm" onClick={() => void auth.signoutRedirect()}><LogOutIcon /> Sign out</Button>
        </div>
      </header>
      <main className="mx-auto max-w-3xl space-y-10 px-6 pb-16">
        <div className="space-y-2">
          <h1 className="text-[1.75rem] leading-tight font-semibold tracking-[-0.02em]">Welcome{me.name ? `, ${me.name.split(' ')[0]}` : ''}</h1>
          <p className="text-muted-foreground">One step left: tell us who you run exams for.</p>
        </div>
        {isPending ? <Skeleton className="h-96 w-full rounded-xl" /> : error ? <ProblemMessage error={error} /> : (
          <>
            {state.invitations.length > 0 && <Invitations state={state} />}
            <CreateOrganization me={me} afterInvitations={state.invitations.length > 0} />
          </>
        )}
      </main>
    </div>
  )
}

/** After joining: a new token, which carries the organization and the roles; then the app starts afresh. */
function useEnter() {
  const auth = useAuth()
  const queryClient = useQueryClient()
  return async (welcome: string) => {
    await auth.signinSilent()
    queryClient.clear()
    toast.success(welcome)
  }
}

function Invitations({ state }: { state: OnboardingState }) {
  const join = useJoinAsCandidate()
  const enter = useEnter()
  return (
    <section className="space-y-3" aria-labelledby="invited">
      <h2 id="invited" className="text-lg font-semibold">You are invited</h2>
      {state.invitations.map((invitation) => (
        <div key={invitation.organizationId} className="flex flex-wrap items-center justify-between gap-4 rounded-xl border bg-card p-5 shadow-sheet">
          <div className="min-w-0 space-y-1">
            <p className="font-medium">{invitation.organizationName}</p>
            <p className="text-sm text-muted-foreground">
              {invitation.sessions.length === 1 ? invitation.sessions[0] : `${invitation.sessions.length} exams: ${invitation.sessions.join(', ')}`}
            </p>
          </div>
          <Button disabled={join.isPending} onClick={() => join.mutate(invitation.organizationId, {
            onSuccess: () => void enter(`You joined ${invitation.organizationName}.`),
            onError: (e) => toast.error(e.message),
          })}>
            Continue as a {WORDING[invitation.type as OrganizationType].candidate.toLowerCase()} <ArrowRightIcon />
          </Button>
        </div>
      ))}
    </section>
  )
}

function CreateOrganization({ me, afterInvitations }: { me: Me; afterInvitations: boolean }) {
  const create = useCreateOrganization()
  const enter = useEnter()
  const [type, setType] = useState<OrganizationType>()
  const [name, setName] = useState('')
  const [country, setCountry] = useState('TN')
  const [billingEmail, setBillingEmail] = useState(me.email ?? '')
  const chosen = TYPES.find((t) => t.type === type)

  function submit(event: FormEvent) {
    event.preventDefault()
    if (!type) return
    create.mutate({ name: name.trim(), type, country, billingEmail: billingEmail.trim() || null }, {
      onSuccess: (joined) => void enter(`${joined.name} is ready. Your first session is free.`),
    })
  }

  return (
    <section className="space-y-6" aria-labelledby="create">
      <h2 id="create" className="text-lg font-semibold">{afterInvitations ? 'Or create your own organization' : 'Create your organization'}</h2>
      <div role="radiogroup" aria-label="Kind of organization" className="grid gap-3 sm:grid-cols-2">
        {TYPES.map(({ type: value, icon: Icon, title, text }) => (
          <button key={value} type="button" role="radio" aria-checked={type === value} onClick={() => setType(value)}
            className={cn('flex gap-4 rounded-xl border bg-card p-4 text-left shadow-sheet transition-colors hover:border-primary/50',
              type === value && 'border-primary ring-2 ring-primary/20')}>
            <span className={cn('grid size-10 shrink-0 place-items-center rounded-lg', type === value ? 'bg-primary text-primary-foreground' : 'bg-accent text-primary')}>
              <Icon className="size-5" />
            </span>
            <span className="space-y-0.5">
              <span className="block font-medium">{title}</span>
              <span className="block text-sm text-muted-foreground">{text}</span>
            </span>
          </button>
        ))}
      </div>

      {chosen && (
        <form onSubmit={submit} className="space-y-5 rounded-xl border bg-card p-6 shadow-sheet animate-in fade-in-0 slide-in-from-top-1">
          <div className="space-y-2">
            <Label htmlFor="organization-name">{chosen.nameLabel}</Label>
            <Input id="organization-name" value={name} onChange={(e) => setName(e.target.value)} placeholder={chosen.placeholder}
              minLength={2} maxLength={120} required autoFocus />
          </div>
          <div className="grid gap-5 sm:grid-cols-2">
            <div className="space-y-2">
              <Label htmlFor="organization-country">Country</Label>
              <select id="organization-country" value={country} onChange={(e) => setCountry(e.target.value)}
                className="h-9 w-full rounded-md border border-input bg-transparent px-3 text-sm shadow-xs focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none dark:bg-input/30">
                {COUNTRIES.map(([code, label]) => <option key={code} value={code}>{label}</option>)}
              </select>
            </div>
            <div className="space-y-2">
              <Label htmlFor="billing-email">Invoices go to</Label>
              <Input id="billing-email" type="email" value={billingEmail} onChange={(e) => setBillingEmail(e.target.value)} maxLength={254} />
            </div>
          </div>
          <p className="text-sm text-muted-foreground">
            You will own it: you create exams, invite {WORDING[chosen.type].candidates} and pay per session. Your first session is free, up
            to 30 {WORDING[chosen.type].candidates}.
          </p>
          {create.error && <ProblemMessage error={create.error} />}
          <Button type="submit" size="lg" disabled={create.isPending || name.trim().length < 2}>
            {create.isPending ? 'Creating…' : 'Create and continue'} <ArrowRightIcon />
          </Button>
        </form>
      )}
    </section>
  )
}
