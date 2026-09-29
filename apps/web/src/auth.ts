import { User } from 'oidc-client-ts'
import type { AuthProviderProps } from 'react-oidc-context'

const authority = 'http://localhost:8081/realms/proctorlab'
const clientId = 'web'

/** Keycloak login with the authorization code flow and PKCE (public client "web"). */
export const oidcConfig: AuthProviderProps = {
  authority,
  client_id: clientId,
  redirect_uri: window.location.origin,
  post_logout_redirect_uri: window.location.origin,
  // Remove ?code=…&state=… from the address bar once the login has completed.
  onSigninCallback: () => window.history.replaceState({}, document.title, window.location.pathname),
}

/** The current access token, read from the session storage that oidc-client-ts writes. */
export function accessToken(): string | undefined {
  const stored = sessionStorage.getItem(`oidc.user:${authority}:${clientId}`)
  return stored ? User.fromStorageString(stored).access_token : undefined
}
