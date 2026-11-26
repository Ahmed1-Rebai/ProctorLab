import { useEffect } from 'react'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import { useAuth } from 'react-oidc-context'
import { Layout } from '@/app/Layout'
import { RequireProctor, RequireStaff } from '@/app/roles'
import { AttemptPage } from '@/pages/AttemptPage'
import { CertificateDesignerPage } from '@/pages/CertificateDesignerPage'
import { BillingPage } from '@/pages/BillingPage'
import { CheckoutPage } from '@/pages/CheckoutPage'
import { ExamEditorPage } from '@/pages/ExamEditorPage'
import { ExamsPage } from '@/pages/ExamsPage'
import { HomePage } from '@/pages/HomePage'
import { NewExamPage } from '@/pages/NewExamPage'
import { EnvironmentPage } from '@/pages/EnvironmentPage'
import { EnvironmentsPage } from '@/pages/EnvironmentsPage'
import { MonitorPage } from '@/pages/MonitorPage'
import { ReviewPage } from '@/pages/ReviewPage'
import { SessionPage } from '@/pages/SessionPage'
import { SignInPage } from '@/pages/SignInPage'
import { WelcomePage } from '@/welcome/WelcomePage'
import { OnboardingPage } from '@/pages/OnboardingPage'
import { useMe } from '@/api/queries'
import { signinArgs } from '@/auth'
import { Skeleton } from '@proctorlab/ui/components/skeleton'

export default function App() {
  const auth = useAuth()

  useEffect(() => {
    if (!auth.isAuthenticated && !auth.isLoading && !auth.error) {
      const search = window.location.search
      const pathname = window.location.pathname
      const params = new URLSearchParams(search)
      if (params.get('signup') === 'true' || params.has('signup') || pathname === '/signup') {
        void auth.signinRedirect(signinArgs({ prompt: 'create' }))
      } else if (params.get('signin') === 'true' || params.has('signin') || pathname === '/signin') {
        void auth.signinRedirect(signinArgs())
      }
    }
  }, [auth.isAuthenticated, auth.isLoading, auth.error, auth])

  if (auth.isLoading) {
    return <div className="grid min-h-svh place-items-center text-muted-foreground">Loading…</div>
  }
  if (!auth.isAuthenticated) {
    const onSignIn = () => auth.signinRedirect(signinArgs())
    // OpenID Connect's prompt=create: Keycloak opens its sign-up page instead of the sign-in page.
    const onSignUp = () => auth.signinRedirect(signinArgs({ prompt: 'create' }))
    // A failed sign-in says what went wrong; otherwise a visitor first sees what ProctorLab is.
    if (auth.error) return <SignInPage error={auth.error} onSignIn={onSignIn} onSignUp={onSignUp} />
    return <WelcomePage onSignIn={onSignIn} onSignUp={onSignUp} />
  }

  return <SignedIn />
}

/** Signed in: a new account without an organization creates one (or joins the one that invited it) first. */
function SignedIn() {
  const { data: me, isPending } = useMe()
  if (isPending) {
    return <div className="grid min-h-svh place-items-center"><Skeleton className="h-40 w-full max-w-xl" /></div>
  }
  if (me && !me.institution) return <OnboardingPage me={me} />
  return (
    <BrowserRouter>
      <Routes>
        {/* The checkout fills the screen, without the sidebar. */}
        <Route path="checkout/:paymentId" element={<RequireStaff><CheckoutPage /></RequireStaff>} />
        {/* So does an exam being taken: nothing but the exam. */}
        <Route path="attempts/:attemptId" element={<AttemptPage />} />
        <Route element={<Layout />}>
          <Route path="billing" element={<RequireStaff><BillingPage /></RequireStaff>} />
          <Route index element={<HomePage />} />
          <Route path="exams" element={<RequireStaff><ExamsPage /></RequireStaff>} />
          <Route path="exams/new" element={<RequireStaff><NewExamPage /></RequireStaff>} />
          <Route path="exams/:examId" element={<RequireStaff><ExamEditorPage /></RequireStaff>} />
          <Route path="exams/:examId/certificate" element={<RequireStaff><CertificateDesignerPage /></RequireStaff>} />
          <Route path="environments" element={<RequireStaff><EnvironmentsPage /></RequireStaff>} />
          <Route path="environments/:environmentId" element={<RequireStaff><EnvironmentPage /></RequireStaff>} />
          <Route path="sessions/:sessionId" element={<RequireStaff><SessionPage /></RequireStaff>} />
          <Route path="sessions/:sessionId/attempts/:attemptId" element={<RequireStaff><ReviewPage /></RequireStaff>} />
          <Route path="sessions/:sessionId/monitor" element={<RequireProctor><MonitorPage /></RequireProctor>} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}
