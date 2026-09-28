import type { AuthProviderProps } from 'react-oidc-context'

/** Keycloak login with the authorization code flow and PKCE (public client "web"). */
export const oidcConfig: AuthProviderProps = {
  authority: 'http://localhost:8081/realms/proctorlab',
  client_id: 'web',
  redirect_uri: window.location.origin,
  post_logout_redirect_uri: window.location.origin,
  // Remove ?code=…&state=… from the address bar once the login has completed.
  onSigninCallback: () => window.history.replaceState({}, document.title, window.location.pathname),
}
