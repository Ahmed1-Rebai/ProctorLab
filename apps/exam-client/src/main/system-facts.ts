import { execFile } from 'node:child_process'
import { readFile } from 'node:fs/promises'
import { promisify } from 'node:util'
import { app, screen } from 'electron'
import si from 'systeminformation'
import { looksVirtual, type SystemFacts } from '../shared/system-check.js'

const run = promisify(execFile)

/** Screens, running programs and virtual-machine signs on this computer. */
export async function collectSystemFacts(): Promise<SystemFacts> {
  const [processNames, os, virtualMachine] = await Promise.all([runningProcessNames(), si.osInfo(), isVirtualMachine()])
  return {
    clientVersion: app.getVersion(),
    os: `${os.distro} ${os.release} (${os.arch})`.trim(),
    displays: countDisplays(),
    processNames,
    virtualMachine,
  }
}

export const countDisplays = () => screen.getAllDisplays().length

export async function runningProcessNames(): Promise<string[]> {
  const procs = (await si.processes()).list
  const names = new Set<string>()
  for (const proc of procs) {
    if (proc.name) names.add(proc.name)
    if (proc.path) {
      const base = proc.path.split(/[/\\]/).pop()
      if (base) names.add(base)
    }
  }
  return [...names]
}

async function isVirtualMachine(): Promise<boolean> {
  if (process.platform === 'linux') return linuxVirtualMachine()
  // Windows and macOS: the hardware model and manufacturer the firmware reports.
  const [system, bios] = await Promise.all([si.system(), si.bios().catch(() => ({ vendor: '', version: '' }))])
  return system.virtual || looksVirtual(system.model, system.manufacturer) || looksVirtual('', bios.vendor || '')
}

/**
 * On Linux, systemd-detect-virt reads the processor and firmware; without systemd, the processor's
 * "hypervisor" flag and the firmware's model name are checked. (systeminformation's own answer is
 * not used on Linux: it also searches the kernel log, where a real computer able to run virtual
 * machines logs lines such as "kvm_amd: Virtual GIF supported".)
 */
async function linuxVirtualMachine(): Promise<boolean> {
  try {
    await run('systemd-detect-virt', ['--vm'])
    return true // exit code 0: a virtual machine was detected
  } catch (error) {
    if ((error as { code?: unknown }).code === 1) return false // "none"
  }
  const [cpuinfo, vendor, product, biosVendor, boardVendor] = await Promise.all(
    [
      '/proc/cpuinfo',
      '/sys/class/dmi/id/sys_vendor',
      '/sys/class/dmi/id/product_name',
      '/sys/class/dmi/id/bios_vendor',
      '/sys/class/dmi/id/board_vendor',
    ].map((file) => readFile(file, 'utf8').catch(() => '')),
  )
  return (
    /^flags\s*:.*\bhypervisor\b/m.test(cpuinfo) ||
    looksVirtual(product.trim(), vendor.trim()) ||
    looksVirtual('', biosVendor.trim()) ||
    looksVirtual('', boardVendor.trim())
  )
}
