export type Profile = { id: string; email: string; displayName: string; roles: string[] }
export type Session = { user: Profile | null; google: boolean }

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message)
  }
}

export function messageFor(error: unknown) {
  if (error instanceof DOMException && error.name === 'TimeoutError')
    return 'The request timed out. Refresh to check for saved changes.'
  return error instanceof ApiError ? error.message : 'Unable to reach Luma. Please try again.'
}

let csrf: Promise<string> | undefined
export function clearToken() {
  csrf = undefined
}

export async function api<T = void>(
  path: string,
  method = 'GET',
  body?: unknown,
  signal?: AbortSignal,
): Promise<T> {
  const headers = new Headers()
  if (method !== 'GET') {
    csrf ??= api<{ token: string }>('/auth/csrf')
      .then((value) => value.token)
      .catch((error) => {
        clearToken()
        throw error
      })
    headers.set('X-CSRF-TOKEN', await csrf)
    if (body !== undefined) headers.set('Content-Type', 'application/json')
  }
  const response = await fetch('/api/v1' + path, {
    method,
    headers,
    signal: signal
      ? AbortSignal.any([signal, AbortSignal.timeout(30000)])
      : AbortSignal.timeout(30000),
    credentials: 'same-origin',
    cache: 'no-store',
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) {
    if ((response.status === 401 && path !== '/auth/login') || response.status === 403) {
      clearToken()
      window.dispatchEvent(new Event('luma-session-check'))
    }
    const problem = await response.json().catch(() => null)
    throw new ApiError(response.status, problem?.detail || 'Luma could not complete this request.')
  }
  if (
    ['/auth/login', '/auth/logout', '/auth/reset'].includes(path) ||
    (path === '/me' && method === 'DELETE')
  )
    clearToken()
  if (response.headers.get('content-type')?.includes('application/json')) return response.json()
  if (method === 'GET' || response.status === 200)
    throw new ApiError(503, 'The account service is unavailable.')
  return undefined as T
}

// Keep bearer links out of browser history and router state.
export function consumeFragment(location: Location, history: History) {
  const token = new URLSearchParams(location.hash.slice(1)).get('token')
  if (token !== null) history.replaceState(history.state, '', location.pathname + location.search)
  return token && /^[a-zA-Z0-9_-]{43}$/.test(token) ? token : null
}
