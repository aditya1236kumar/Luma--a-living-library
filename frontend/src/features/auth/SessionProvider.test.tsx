// @vitest-environment jsdom
import '@testing-library/jest-dom/vitest'
import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Routes, Route } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { ProtectedRoute, SessionProvider } from './SessionProvider'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

function setup() {
  const client = new QueryClient({ defaultOptions: { queries: { gcTime: Infinity } } })
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/documents']}>
        <SessionProvider>
          <Routes>
            <Route element={<ProtectedRoute />}>
              <Route path="/documents" element={<p>Private documents</p>} />
            </Route>
            <Route path="/login" element={<p>Login required</p>} />
          </Routes>
        </SessionProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return client
}

it('blocks protected content on outage and retries without assuming a logout', async () => {
  const user = userEvent.setup()
  const fetcher = vi
    .fn()
    .mockRejectedValueOnce(new TypeError('offline'))
    .mockResolvedValueOnce(Response.json({ user: { id: 'alice' }, google: false }))
  vi.stubGlobal('fetch', fetcher)
  setup()
  expect(await screen.findByRole('alert')).toHaveTextContent(/unavailable/)
  expect(screen.queryByText('Private documents')).not.toBeInTheDocument()
  expect(screen.queryByText('Login required')).not.toBeInTheDocument()
  await user.click(screen.getByRole('button', { name: 'Retry' }))
  expect(await screen.findByText('Private documents')).toBeVisible()
})

it('evicts private queries on session expiry without losing public cache entries', async () => {
  vi.stubGlobal(
    'fetch',
    vi
      .fn()
      .mockResolvedValueOnce(Response.json({ user: { id: 'alice' }, google: false }))
      .mockResolvedValueOnce(Response.json({ user: null, google: false })),
  )
  const client = setup()
  expect(await screen.findByText('Private documents')).toBeVisible()
  const documents = ['private', 'alice', 'documents']
  client.setQueryData(documents, ['private title'])
  client.setQueryData(['discovery', 'book'], 'public title')
  window.dispatchEvent(new Event('luma-session-check'))
  expect(await screen.findByText('Login required')).toBeVisible()
  expect(client.getQueryData(documents)).toBeUndefined()
  expect(client.getQueryData(['discovery', 'book'])).toBe('public title')
  expect(client.getQueryData(['session'])).toMatchObject({ expired: true })
})
