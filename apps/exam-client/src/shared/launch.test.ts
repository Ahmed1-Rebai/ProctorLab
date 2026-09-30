import { describe, expect, it } from 'vitest'
import { findLaunchArgument, parseLaunchLink } from './launch'

const TICKET = 'Qm9vdHN0cmFwLXRpY2tldC0xMjM0NTY3OA'

describe('parseLaunchLink', () => {
  it('reads the ticket and the API address', () => {
    expect(parseLaunchLink(`proctorlab://launch?ticket=${TICKET}&api=http%3A%2F%2Flocalhost%3A8000`))
      .toEqual({ ticket: TICKET, api: 'http://localhost:8000' })
  })

  it('keeps a path on the API address, without the trailing slash', () => {
    expect(parseLaunchLink(`proctorlab://launch?ticket=${TICKET}&api=https%3A%2F%2Fexams.example.edu%2Fproctorlab%2F`)?.api)
      .toBe('https://exams.example.edu/proctorlab')
  })

  it.each([
    ['another scheme', `https://launch?ticket=${TICKET}&api=http://localhost:8000`],
    ['another action', `proctorlab://open?ticket=${TICKET}&api=http://localhost:8000`],
    ['no ticket', 'proctorlab://launch?api=http://localhost:8000'],
    ['a malformed ticket', 'proctorlab://launch?ticket=abc&api=http://localhost:8000'],
    ['no API address', `proctorlab://launch?ticket=${TICKET}`],
    ['an API address that is not http', `proctorlab://launch?ticket=${TICKET}&api=file:///etc/passwd`],
    ['an API address with credentials', `proctorlab://launch?ticket=${TICKET}&api=http://user:pass@localhost:8000`],
    ['not a URL', 'launch the exam'],
  ])('refuses %s', (_, link) => {
    expect(parseLaunchLink(link)).toBeNull()
  })
})

describe('findLaunchArgument', () => {
  it('finds the link among the command-line arguments', () => {
    expect(findLaunchArgument(['/usr/bin/electron', '.', '--no-sandbox', 'proctorlab://launch?ticket=x'])).toBe('proctorlab://launch?ticket=x')
    expect(findLaunchArgument(['/usr/bin/electron', '.'])).toBeUndefined()
  })
})
