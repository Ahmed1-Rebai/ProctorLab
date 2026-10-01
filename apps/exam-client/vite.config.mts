import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig, type Plugin } from 'vite'

/**
 * The built window only loads its own files (MediaPipe compiles WebAssembly and fetches its models
 * from them); in development Vite needs inline scripts and its websocket.
 */
const contentSecurityPolicy: Plugin = {
  name: 'content-security-policy',
  apply: 'build',
  transformIndexHtml: (html) => html.replace('<head>', `<head>
    <meta http-equiv="Content-Security-Policy" content="default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; media-src 'self' blob: mediastream:; font-src 'self' data:; connect-src 'self'; frame-src http: https:; object-src 'none'; base-uri 'none'; form-action 'none'" />`),
}

export default defineConfig({
  root: 'src/renderer',
  // Relative asset paths: the built window is loaded from a file.
  base: './',
  plugins: [react(), tailwindcss(), contentSecurityPolicy],
  build: {
    outDir: '../../dist',
    emptyOutDir: true,
  },
  server: {
    port: 5174,
    strictPort: true,
  },
})
