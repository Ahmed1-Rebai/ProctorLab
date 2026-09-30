import createClient, { type Client, type Middleware } from 'openapi-fetch'
import type { components, paths } from './schema'

export type Schemas = components['schemas']
export type ApiClient = Client<paths>

/** An RFC 9457 problem returned by the API. */
export type Problem = {
  title?: string
  detail?: string
  status?: number
  errors?: { field: string; message: string }[]
}

export class ApiError extends Error {
  readonly problem: Problem
  readonly status: number

  constructor(problem: Problem, status: number) {
    super(problem.detail ?? problem.title ?? `The request failed with status ${status}.`)
    this.problem = problem
    this.status = status
  }
}

export type ApiClientOptions = {
  /** Where the API is reached, e.g. the web app's own origin (its server forwards /api). */
  baseUrl: string
  /** The bearer token to send, read on every request. */
  accessToken?: () => string | undefined
  /** Replaces the browser's fetch, e.g. to send requests through the Secure Client's main process. */
  fetch?: (request: Request) => Promise<Response>
}

/** Typed client generated from the API's OpenAPI description (npm run generate -w packages/api-client). */
export function createApiClient({ baseUrl, accessToken, fetch }: ApiClientOptions): ApiClient {
  const client = createClient<paths>({ baseUrl, fetch })
  if (accessToken) {
    const bearerToken: Middleware = {
      onRequest({ request }) {
        const token = accessToken()
        if (token) request.headers.set('Authorization', `Bearer ${token}`)
        return request
      },
    }
    client.use(bearerToken)
  }
  return client
}

/** Returns the data of a successful response, or throws the server's problem as an ApiError. */
export function unwrap<T>(result: { data?: T; error?: unknown; response: Response }): T {
  if (result.error !== undefined || !result.response.ok) {
    throw new ApiError((result.error ?? {}) as Problem, result.response.status)
  }
  return result.data as T
}
