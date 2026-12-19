import { describe, it, expect, vi, afterEach } from 'vitest'
import { api, clearToken, consumeFragment } from './client'

afterEach(() => {
  clearToken()
  vi.unstubAllGlobals()
})
describe('account client', () => {
  it('uses the session CSRF header and refreshes it after login', async () => {
    const send = vi
      .fn()
      .mockResolvedValueOnce(Response.json({ token: 'first' }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))
      .mockResolvedValueOnce(Response.json({ token: 'second' }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))
    vi.stubGlobal('fetch', send)
    await api('/auth/login', 'POST', {})
    await api('/auth/logout', 'POST')
    expect(send.mock.calls[1][1].headers.get('X-CSRF-TOKEN')).toBe('first')
    expect(send.mock.calls[3][1].headers.get('X-CSRF-TOKEN')).toBe('second')
    expect(send.mock.calls[1][1].credentials).toBe('same-origin')
  })
  it('removes the token fragment without putting it into router history', () => {
    const replaceState = vi.fn()
    const token = 'a'.repeat(43)
    expect(
      consumeFragment(
        { hash: '#token=' + token, pathname: '/verify', search: '' } as Location,
        { replaceState, state: null } as unknown as History,
      ),
    ).toBe(token)
    expect(replaceState).toHaveBeenCalledWith(null, '', '/verify')
  })
  it('surfaces a rejected login instead of treating it as a lost session', async () => {
    vi.stubGlobal(
      'fetch',
      vi
        .fn()
        .mockResolvedValueOnce(Response.json({ token: 'csrf' }))
        .mockResolvedValueOnce(Response.json({ detail: 'Invalid credentials' }, { status: 401 })),
    )
    await expect(api('/auth/login', 'POST', {})).rejects.toMatchObject({
      status: 401,
      message: 'Invalid credentials',
    })
  })
})
