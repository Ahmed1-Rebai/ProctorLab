import { ApiProvider } from '@proctorlab/api-client'
import { Toaster } from '@proctorlab/ui/components/sonner'
import { followSystemColorScheme } from '@proctorlab/ui/lib/color-scheme'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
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

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <AuthProvider {...oidcConfig}>
      <ApiProvider client={api}>
        <QueryClientProvider client={queryClient}>
          <App />
          <Toaster richColors position="bottom-right" />
        </QueryClientProvider>
      </ApiProvider>
    </AuthProvider>
  </StrictMode>,
)
