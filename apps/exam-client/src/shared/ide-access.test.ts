import { describe, expect, it } from 'vitest'
import { IdeAccess } from './ide-access'

const ID = '3f2c1d4e-5a6b-4c7d-8e9f-0a1b2c3d4e5f'
const TOKEN = 'eyJhbGciOiJIUzI1NiJ9.eyJ3aWQiOiIxIn0.c2lnbmF0dXJl'

function authorized(base = 'http://localhost:8000') {
  const access = new IdeAccess()
  const frame = access.authorize(base, `/workspaces/${ID}/`, TOKEN)
  return { access, frame }
}

describe('IdeAccess', () => {
  it('names the frame address and lets that workspace through, with the token', () => {
    const { access, frame } = authorized()
    expect(frame).toBe(`http://localhost:8000/workspaces/${ID}/`)
    for (const url of [`http://localhost:8000/workspaces/${ID}/`, `http://localhost:8000/workspaces/${ID}/static/a.js?x=1`,
      `ws://localhost:8000/workspaces/${ID}/stable-abc/socket`]) {
      expect(access.allows(url)).toBe(true)
      expect(access.authorization(url)).toBe(`Bearer ${TOKEN}`)
    }
  })

  it('lets nothing else through, and gives the token to nothing else', () => {
    const { access } = authorized()
    for (const url of [
      'https://open-vsx.org/vscode/gallery',
      'http://localhost:8000/api/attempts',
      `http://localhost:8000/workspaces/${ID.replace('3f2c', '0000')}/`,
      `http://localhost:8000/workspaces/${ID}/../other/`,
      `http://localhost:8000/workspaces/${ID}/%2e%2e/%2e%2e/api/me`,
      `http://localhost:8001/workspaces/${ID}/`,
      `https://localhost:8000/workspaces/${ID}/`,
      `ws://localhost:8001/workspaces/${ID}/`,
      `http://localhost:8000.evil.example/workspaces/${ID}/`,
      `ftp://localhost:8000/workspaces/${ID}/`,
      'not a url',
    ]) {
      expect(access.allows(url), url).toBe(false)
      expect(access.authorization(url), url).toBeUndefined()
    }
  })

  it('follows an API address that has a path, and https with wss', () => {
    const { access, frame } = authorized('https://exams.example.edu/proctorlab/')
    expect(frame).toBe(`https://exams.example.edu/proctorlab/workspaces/${ID}/`)
    expect(access.allows(`wss://exams.example.edu/proctorlab/workspaces/${ID}/socket`)).toBe(true)
    expect(access.allows(`https://exams.example.edu/workspaces/${ID}/`)).toBe(false)
  })

  it('refuses what is not a workspace or a token', () => {
    const access = new IdeAccess()
    for (const [path, token] of [
      [`/workspaces/${ID}`, TOKEN], ['/api/me', TOKEN], [`/workspaces/${ID}/x/`, TOKEN], ['/workspaces/not-an-id/', TOKEN],
      [`/workspaces/${ID}/`, 'not a token'], [`/workspaces/${ID}/`, ''],
    ]) {
      expect(() => access.authorize('http://localhost:8000', path, token), `${path} ${token}`).toThrow()
    }
    expect(access.allows(`http://localhost:8000/workspaces/${ID}/`)).toBe(false)
  })

  it('lets nothing through once cleared, or before anything was authorized', () => {
    const { access } = authorized()
    access.clear()
    expect(access.allows(`http://localhost:8000/workspaces/${ID}/`)).toBe(false)
    expect(new IdeAccess().authorization(`http://localhost:8000/workspaces/${ID}/`)).toBeUndefined()
  })
})
