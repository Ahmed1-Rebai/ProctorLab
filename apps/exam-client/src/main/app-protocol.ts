import { readFile } from 'node:fs/promises'
import path from 'node:path'
import { protocol } from 'electron'

/**
 * The built window is served from app://proctorlab/ instead of file://: a real origin, so the
 * content security policy's 'self' means exactly the app's files, and fetch() works (MediaPipe
 * loads its runtime and models with it).
 */
export const APP_ORIGIN = 'app://proctorlab'

const TYPES: Record<string, string> = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.woff2': 'font/woff2',
  '.wasm': 'application/wasm',
  '.task': 'application/octet-stream',
  '.tflite': 'application/octet-stream',
}

/** Must run before the app is ready. */
export function registerAppScheme() {
  protocol.registerSchemesAsPrivileged([{ scheme: 'app', privileges: { standard: true, secure: true, supportFetchAPI: true } }])
}

/** Serves the files of the built window (dist/), and nothing outside it. */
export function serveApp(distDir: string) {
  const root = path.resolve(distDir)
  protocol.handle('app', async (request) => {
    const url = new URL(request.url)
    const file = path.resolve(root, `.${decodeURIComponent(url.pathname)}`)
    if (url.host !== 'proctorlab' || (file !== root && !file.startsWith(root + path.sep))) {
      return new Response('Not found', { status: 404 })
    }
    try {
      const body = await readFile(file)
      return new Response(body, { headers: { 'Content-Type': TYPES[path.extname(file)] ?? 'application/octet-stream' } })
    } catch {
      return new Response('Not found', { status: 404 })
    }
  })
}
