import { useEffect, useState } from 'react'
import { useAuth } from 'react-oidc-context'
import { fetchMe, type Me } from './api'

export default function App() {
  const auth = useAuth()
  const token = auth.user?.access_token
  const [me, setMe] = useState<Me | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!token) {
      setMe(null)
      return
    }
    setError(null)
    fetchMe(token)
      .then(setMe)
      .catch((e: Error) => setError(e.message))
  }, [token])

  return (
    <div className="shell">
      <header className="topbar">
        <picture>
          <source srcSet="/proctorlab-logo-dark.svg" media="(prefers-color-scheme: dark)" />
          <img src="/proctorlab-logo.svg" alt="ProctorLab" className="logo" />
        </picture>
      </header>
      <main className="center">
        {auth.isLoading ? (
          <p className="muted">Loading…</p>
        ) : auth.error ? (
          <section className="card">
            <h1>Sign-in failed</h1>
            <p className="error">{auth.error.message}</p>
            <button onClick={() => auth.signinRedirect()}>Try again</button>
          </section>
        ) : !auth.isAuthenticated ? (
          <section className="card">
            <p className="eyebrow">Proctored exams in real development environments</p>
            <h1>Sign in to ProctorLab</h1>
            <p className="muted">Use your institution account.</p>
            <button onClick={() => auth.signinRedirect()}>Sign in</button>
          </section>
        ) : (
          <section className="card">
            <p className="eyebrow">Signed in</p>
            <h1>{me?.name ?? auth.user?.profile.name ?? 'Welcome'}</h1>
            {error && <p className="error">{error}</p>}
            {me && (
              <dl className="facts">
                <dt>Username</dt>
                <dd>{me.username}</dd>
                <dt>Email</dt>
                <dd>{me.email ?? '—'}</dd>
                <dt>Roles</dt>
                <dd className="roles">
                  {me.roles.length ? me.roles.map((role) => <span key={role}>{role}</span>) : '—'}
                </dd>
              </dl>
            )}
            <p className="note">Loaded from GET /api/me through the Edge Gateway.</p>
            <button className="secondary" onClick={() => auth.signoutRedirect()}>
              Sign out
            </button>
          </section>
        )}
      </main>
    </div>
  )
}

