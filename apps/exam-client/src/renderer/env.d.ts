/// <reference types="vite/client" />
import type { SecureClientBridge } from '../shared/ipc'

declare global {
  interface Window {
    /** Exposed by the preload script. */
    proctorlab: SecureClientBridge
  }
}
