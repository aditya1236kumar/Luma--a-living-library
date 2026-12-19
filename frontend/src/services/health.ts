import type { Readiness } from '../types/health'

export async function fetchReadiness(signal: AbortSignal): Promise<Readiness> {
  const response = await fetch('/api/v1/health', {
    signal: AbortSignal.any([signal, AbortSignal.timeout(8000)]),
    cache: 'no-store',
  })
  const data: unknown = await response.json()
  if (data && typeof data === 'object' && 'status' in data) {
    if (response.status === 200 && data.status === 'UP') return 'UP'
    if (response.status === 503 && data.status === 'DOWN') return 'DOWN'
  }
  throw new Error('Unexpected readiness response')
}
