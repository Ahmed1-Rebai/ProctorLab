import { ApiProvider } from '@proctorlab/api-client'
import { Toaster } from '@proctorlab/ui/components/sonner'
import { followSystemColorScheme } from '@proctorlab/ui/lib/color-scheme'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { lazy, StrictMode, Suspense } from 'react'
import { createRoot } from 'react-dom/client'
import { AuthProvider } from 'react-oidc-context'
import { api, ApiError } from '@/api/client'
import App from './App'
import { oidcConfig } from './auth'
import './styles.css'

followSystemColorScheme()

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 10_000,
      // Client errors (4xx) will not fix themselves: retry only network and server errors.
      retry: (failures, error) => !(error instanceof ApiError && error.status < 500) && failures < 2,
    },
  },
})

// The check-in on a candidate's phone: no Keycloak sign-in, the code shown on the computer is the key.
const CheckInApp = lazy(() => import('./checkin/CheckInApp').then((m) => ({ default: m.CheckInApp })))
const VerifyApp = lazy(() => import('./verify/VerifyApp').then((m) => ({ default: m.VerifyApp })))
// A certificate's public page: no sign-in either.
const verify = window.location.pathname === '/verify' || window.location.pathname.startsWith('/verify/')
const PricingApp = lazy(() => import('./pricing/PricingApp').then((m) => ({ default: m.PricingApp })))
// The prices and their calculator: public.
const pricing = window.location.pathname === '/pricing'
const phoneCheckIn = window.location.pathname === '/checkin' || window.location.pathname.startsWith('/checkin/')

createRoot(document.getElementById('root')!).render(
  pricing ? (
    <StrictMode>
      <Suspense><PricingApp /></Suspense>
    </StrictMode>
  ) : verify ? (
    <StrictMode>
      <Suspense><VerifyApp /></Suspense>
    </StrictMode>
  ) : phoneCheckIn ? (
    <StrictMode>
      <Suspense><CheckInApp /></Suspense>
      <Toaster richColors position="top-center" />
    </StrictMode>
  ) : (
    <StrictMode>
      <AuthProvider {...oidcConfig}>
        <ApiProvider client={api}>
          <QueryClientProvider client={queryClient}>
            <App />
            <Toaster richColors position="bottom-right" />
          </QueryClientProvider>
        </ApiProvider>
      </AuthProvider>
    </StrictMode>
  ),
)
