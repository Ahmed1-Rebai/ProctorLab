// Development: starts Vite's dev server for the window, then Electron pointing at it.
// Arguments are passed on to Electron, e.g. a launch link:
//   npm run dev -w apps/exam-client -- "proctorlab://launch?ticket=…&api=http://localhost:8000"
import { createServer } from 'vite'
import { runElectron } from './run-electron.mjs'

const server = await createServer({ configFile: 'vite.config.mts' })
await server.listen()

const code = await runElectron(process.argv.slice(2), { VITE_DEV_SERVER_URL: server.resolvedUrls.local[0] })
await server.close()
process.exit(code)
