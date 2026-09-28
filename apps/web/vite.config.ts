import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// In development, API calls go through the Edge Gateway (port 8000), as they will in production.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      '/api': 'http://localhost:8000',
    },
  },
})
