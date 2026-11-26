import { User } from 'oidc-client-ts'
import { themePreference } from '@proctorlab/ui/lib/color-scheme'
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

/**
 * What every sign-in redirect carries besides its own options: the person's light or dark choice (light, dark or system).
 * Keycloak's pages are on another origin and cannot read this app's storage; its theme keeps the choice on its side
 * (infra/keycloak/themes/proctorlab/login/template.ftl), so sign-in, sign-up and the password pages look like the app.
 */
export function signinArgs<T extends object>(args?: T) {
  return { ...args, extraQueryParams: { pl_theme: themePreference() } }
}
