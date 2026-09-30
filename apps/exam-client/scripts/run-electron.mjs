// Starts this app in Electron, for development. Used by dev.mjs and by "npm start".
import { spawn } from 'node:child_process'
import { readFileSync } from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import electron from 'electron'

const appDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')

/** Runs Electron with the given arguments; resolves with its exit code. */
export function runElectron(args, env = {}) {
  const childEnv = { ...process.env, ...env }
  // VS Code's terminals set this, which would make Electron run as plain Node.js.
  delete childEnv.ELECTRON_RUN_AS_NODE
  const child = spawn(electron, [appDir, ...sandboxArgs(), ...args], { stdio: 'inherit', env: childEnv })
  return new Promise((resolve) => child.on('exit', (code) => resolve(code ?? 0)))
}

/**
 * Some Linux systems (Ubuntu 24.04 by default) forbid the unprivileged user namespaces Chromium's
 * sandbox needs, and the development copy of Electron has no setuid helper to fall back on. Only
 * then, and only in development, run without the OS-level sandbox. Installed builds are not affected.
 */
export function sandboxArgs() {
  if (process.platform !== 'linux') return []
  try {
    return readFileSync('/proc/sys/kernel/apparmor_restrict_unprivileged_userns', 'utf8').trim() === '1' ? ['--no-sandbox'] : []
  } catch {
    return []
  }
}

// "npm start": the built app (npm run build first); arguments are passed on, e.g. a launch link.
if (process.argv[1] === fileURLToPath(import.meta.url)) {
  process.exit(await runElectron(process.argv.slice(2)))
}
