/** The scheme the operating system hands to the Secure Client: proctorlab://launch?ticket=…&api=… */
export const PROTOCOL = 'proctorlab'

export type LaunchLink = {
  /** Single-use ticket, exchanged for a client token. */
  ticket: string
  /** Base address of the ProctorLab API (the Edge Gateway), without a trailing slash. */
  api: string
}

/** Reads a launch link; null when it is not a valid ProctorLab link. */
export function parseLaunchLink(value: string): LaunchLink | null {
  let url: URL
  try {
    url = new URL(value)
  } catch {
    return null
  }
  // new URL() reads the part after "proctorlab://" as the host.
  if (url.protocol !== `${PROTOCOL}:` || url.hostname !== 'launch') return null
  const ticket = url.searchParams.get('ticket') ?? ''
  const api = url.searchParams.get('api') ?? ''
  if (!/^[A-Za-z0-9_-]{16,100}$/.test(ticket)) return null
  let apiUrl: URL
  try {
    apiUrl = new URL(api)
  } catch {
    return null
  }
  if ((apiUrl.protocol !== 'https:' && apiUrl.protocol !== 'http:') || apiUrl.username || apiUrl.password) return null
  return { ticket, api: apiUrl.origin + apiUrl.pathname.replace(/\/+$/, '') }
}

/** The launch link among command-line arguments (Windows and Linux pass it there). */
export const findLaunchArgument = (argv: readonly string[]) => argv.find((arg) => arg.startsWith(`${PROTOCOL}://`))
