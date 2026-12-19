import { afterEach, expect, it, vi } from 'vitest'
import { fetchReadiness } from './health'

afterEach(() => {
  vi.unstubAllGlobals()
})

it.each([
  [200, 'UP'],
  [503, 'DOWN'],
] as const)('reads the %i readiness signal', async (status, value) => {
  vi.stubGlobal('fetch', async () => Response.json({ status: value }, { status }))
  await expect(fetchReadiness(new AbortController().signal)).resolves.toBe(value)
})

it('never shows a healthy connection on an inconsistent gateway response', async () => {
  vi.stubGlobal('fetch', async () => Response.json({ status: 'UP' }, { status: 502 }))
  await expect(fetchReadiness(new AbortController().signal)).rejects.toThrow()
})
