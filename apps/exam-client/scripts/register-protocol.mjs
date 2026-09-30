// Development on Linux: makes proctorlab:// links (clicked in the web app) open this development
// copy of the Secure Client. Installed builds register the link themselves.
import { execFileSync } from 'node:child_process'
import { mkdirSync, writeFileSync } from 'node:fs'
import { homedir } from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import electron from 'electron'
import { sandboxArgs } from './run-electron.mjs'

if (process.platform !== 'linux') {
  console.error('This script is for Linux. On Windows and macOS, install a build: npm run dist -w apps/exam-client')
  process.exit(1)
}

const appDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const desktopFile = 'proctorlab-secure-client-dev.desktop'
const applications = path.join(homedir(), '.local/share/applications')
mkdirSync(applications, { recursive: true })
writeFileSync(path.join(applications, desktopFile), `[Desktop Entry]
Type=Application
Name=ProctorLab Secure Client (development)
Exec=env -u ELECTRON_RUN_AS_NODE "${electron}" "${appDir}" ${sandboxArgs().join(' ')} %u
Icon=${path.join(appDir, 'build/icon.png')}
Terminal=false
NoDisplay=true
MimeType=x-scheme-handler/proctorlab;
`)
execFileSync('xdg-mime', ['default', desktopFile, 'x-scheme-handler/proctorlab'])
console.log(`proctorlab:// links now open ${appDir} (run "npm run build -w apps/exam-client" first, or keep "npm run dev" running).`)
