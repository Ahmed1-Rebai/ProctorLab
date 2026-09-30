import { createApiClient } from '@proctorlab/api-client'
import { accessToken } from '@/auth'

export { ApiError, unwrap, type Problem, type Schemas } from '@proctorlab/api-client'

/** The web app's API client: same origin (the dev server or nginx forwards /api), Keycloak token. */
export const api = createApiClient({ baseUrl: window.location.origin, accessToken })
