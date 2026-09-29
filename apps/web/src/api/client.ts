import createClient, { type Middleware } from 'openapi-fetch'
import { accessToken } from '@/auth'
import type { components, paths } from './schema'

export type Schemas = components['schemas']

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

const bearerToken: Middleware = {
  onRequest({ request }) {
    const token = accessToken()
    if (token) request.headers.set('Authorization', `Bearer ${token}`)
    return request
  },
}

/** Typed client generated from the API's OpenAPI description (npm run api:generate). */
export const api = createClient<paths>({ baseUrl: window.location.origin })
api.use(bearerToken)

/** Returns the data of a successful response, or throws the server's problem as an ApiError. */
export function unwrap<T>(result: { data?: T; error?: unknown; response: Response }): T {
  if (result.error !== undefined || !result.response.ok) {
    throw new ApiError((result.error ?? {}) as Problem, result.response.status)
  }
  return result.data as T
}
