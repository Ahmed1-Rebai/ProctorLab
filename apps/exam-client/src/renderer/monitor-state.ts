import { useEffect, useState } from 'react'
import type { MonitorState } from '../shared/ipc'

/** The main process's monitoring state, as it changes. */
export function useMonitorState() {
  const [state, setState] = useState<MonitorState>({ status: 'starting', displays: 1, blockedApps: [] })
  useEffect(() => window.proctorlab.onMonitorState(setState), [])
  return state
}
