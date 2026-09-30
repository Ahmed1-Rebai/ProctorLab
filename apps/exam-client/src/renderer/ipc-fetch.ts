import type { ApiRequest } from '../shared/ipc'

/**
 * A fetch for the typed API client that sends each request through the main process, which adds
 * the client token and talks to the server. Only the path and query of the URL are used.
 */
export async function ipcFetch(request: Request): Promise<Response> {
  const url = new URL(request.url)
  const body = request.method === 'GET' || request.method === 'HEAD' ? undefined : await request.text()
  const response = await window.proctorlab.request({
    method: request.method as ApiRequest['method'],
    path: url.pathname + url.search,
    headers: {
      accept: request.headers.get('accept') ?? 'application/json',
      ...(body ? { 'content-type': request.headers.get('content-type') ?? 'application/json' } : {}),
    },
    body: body || undefined,
  })
  // A Response cannot carry a body with these statuses.
  const empty = response.status === 204 || response.status === 205 || response.status === 304
  return new Response(empty ? null : response.body, {
    status: response.status,
    statusText: response.statusText,
    headers: response.headers,
  })
}
