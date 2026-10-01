// Samples the machine while a k6 test runs: memory and CPU of every workspace (ws-*) and sandbox (run-*, grade-*)
// from `docker stats`, of the platform's own containers, and what the host has left. Stops the workspaces if the host
// runs out of memory, so a load test cannot take the machine down.
//
//   node sample.mjs results/class-samples.jsonl      # until Ctrl+C / SIGTERM, then prints the summary
//   node sample.mjs --summary results/class-samples.jsonl
import { execFileSync } from 'node:child_process'
import { appendFileSync, readFileSync, writeFileSync } from 'node:fs'

const MIN_AVAILABLE_MB = Number(process.env.MIN_AVAILABLE_MB ?? 3000)
const INTERVAL = Number(process.env.INTERVAL ?? 5) * 1000
const toMb = (text) => {
  const m = text.match(/^([\d.]+)\s*(B|KiB|MiB|GiB|kB|MB|GB)/)
  if (!m) return 0
  return Number(m[1]) * { B: 1 / 1048576, KiB: 1 / 1024, kB: 1 / 1000, MiB: 1, MB: 0.954, GiB: 1024, GB: 954 }[m[2]]
}
const meminfo = () => Object.fromEntries(readFileSync('/proc/meminfo', 'utf8').trim().split('\n').map((l) => { const [k, v] = l.split(':'); return [k, parseInt(v) / 1024] }))

function summarize(file) {
  const rows = readFileSync(file, 'utf8').trim().split('\n').filter(Boolean).map((l) => JSON.parse(l))
  const kind = (name) => (name.startsWith('ws-') ? 'workspace' : name.startsWith('run-') || name.startsWith('grade-') ? 'sandbox' : name.startsWith('proctorlab-') ? 'platform' : null)
  const peaks = { workspace: { total: 0, count: 0, perMax: 0 }, sandbox: { total: 0, count: 0, perMax: 0 }, platform: { total: 0, count: 0, perMax: 0 } }
  const cpuSum = { workspace: 0, sandbox: 0 }
  let minAvailable = Infinity
  let maxLoad = 0
  let busiest = null
  const perWorkspace = new Map()
  for (const row of rows) {
    minAvailable = Math.min(minAvailable, row.availableMb)
    maxLoad = Math.max(maxLoad, row.load1)
    const sums = { workspace: 0, sandbox: 0, platform: 0 }
    const counts = { workspace: 0, sandbox: 0, platform: 0 }
    const cpu = { workspace: 0, sandbox: 0 }
    for (const c of row.containers) {
      const k = kind(c.name)
      if (!k) continue
      sums[k] += c.memMb
      counts[k]++
      if (k !== 'platform') cpu[k] += c.cpu
      peaks[k].perMax = Math.max(peaks[k].perMax, c.memMb)
      if (k === 'workspace') perWorkspace.set(c.name, Math.max(perWorkspace.get(c.name) ?? 0, c.memMb))
    }
    for (const k of Object.keys(sums)) if (sums[k] > peaks[k].total) peaks[k] = { ...peaks[k], total: sums[k], count: counts[k] }
    for (const k of Object.keys(cpu)) cpuSum[k] = Math.max(cpuSum[k], cpu[k])
    if (!busiest || sums.workspace > busiest.sums.workspace) busiest = { row, sums, counts }
  }
  const per = peaks.workspace.count ? peaks.workspace.total / peaks.workspace.count : 0
  const out = {
    samples: rows.length,
    workspacesAtPeak: peaks.workspace.count,
    workspaceMemoryTotalMb: Math.round(peaks.workspace.total),
    workspaceMemoryAverageMb: Math.round(per),
    workspaceMemoryHighestMb: Math.round(peaks.workspace.perMax),
    workspaceCpuPeakPercent: Math.round(cpuSum.workspace),
    sandboxesAtPeak: peaks.sandbox.count,
    sandboxMemoryHighestMb: Math.round(peaks.sandbox.perMax),
    sandboxCpuPeakPercent: Math.round(cpuSum.sandbox),
    platformMemoryMb: Math.round(peaks.platform.total),
    hostAvailableMinMb: Math.round(minAvailable),
    hostLoad1Max: maxLoad,
  }
  return out
}

if (process.argv[2] === '--summary') {
  console.log(JSON.stringify(summarize(process.argv[3]), null, 2))
  process.exit(0)
}

const file = process.argv[2]
if (!file) {
  console.error('usage: node sample.mjs <file.jsonl>')
  process.exit(1)
}
writeFileSync(file, '')
let stopping = false
process.on('SIGTERM', () => { stopping = true })
process.on('SIGINT', () => { stopping = true })
while (!stopping) {
  // All running containers in one call (a sandbox may disappear at any moment, so naming them is not safe).
  let lines = []
  try {
    lines = execFileSync('docker', ['stats', '--no-stream', '--format', '{{json .}}'], { timeout: 60_000 }).toString().trim().split('\n')
  }
  catch {
    // the Docker Engine was busy: this sample is skipped
  }
  const containers = lines.filter(Boolean).map((l) => JSON.parse(l)).map((c) => ({ name: c.Name, memMb: toMb(c.MemUsage.split('/')[0].trim()), cpu: parseFloat(c.CPUPerc), pids: Number(c.PIDs) }))
  const names = containers.map((c) => c.name)
  const mem = meminfo()
  const row = { at: new Date().toISOString(), availableMb: Math.round(mem.MemAvailable), load1: Number(readFileSync('/proc/loadavg', 'utf8').split(' ')[0]), containers }
  appendFileSync(file, JSON.stringify(row) + '\n')
  if (row.availableMb < MIN_AVAILABLE_MB) {
    console.error(`GUARD: only ${row.availableMb} MB of memory left on the host, stopping the workspaces`)
    const ws = names.filter((n) => n.startsWith('ws-') || n.startsWith('run-') || n.startsWith('grade-'))
    if (ws.length) execFileSync('docker', ['rm', '-f', ...ws], { stdio: 'ignore' })
  }
  await new Promise((r) => setTimeout(r, INTERVAL))
}
console.log(JSON.stringify(summarize(file), null, 2))
