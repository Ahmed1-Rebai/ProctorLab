import { ApiError, ApiProvider, createApiClient } from '@proctorlab/api-client'
import { Toaster } from '@proctorlab/ui/components/sonner'
import { followSystemColorScheme } from '@proctorlab/ui/lib/color-scheme'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { App } from './App'
import { ipcFetch } from './ipc-fetch'
import './styles.css'

followSystemColorScheme()

// The base URL is only a placeholder: the main process sends the requests to the server the
// launch link named, with the client token.
const api = createApiClient({ baseUrl: 'https://proctorlab.invalid', fetch: ipcFetch })

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: (failures, error) => !(error instanceof ApiError && error.status < 500) && failures < 2,
    },
  },
})

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <ApiProvider client={api}>
      <QueryClientProvider client={queryClient}>
        <App />
        <Toaster richColors position="bottom-right" />
      </QueryClientProvider>
    </ApiProvider>
  </StrictMode>,
)
