// @vitest-environment jsdom
import '@testing-library/jest-dom/vitest'
import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { SessionProvider } from '../features/auth/SessionProvider'
import { ReaderProvider } from '../features/reader/ReaderProvider'
import { HomePage } from './HomePage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

it('renders search and the catalog without Vite cover preload hints', async () => {
  vi.stubGlobal(
    'ResizeObserver',
    class {
      observe() {}
      disconnect() {}
    },
  )
  const client = new QueryClient()
  client.setQueryData(
    ['catalog'],
    [
      {
        isbn: '9780525559474',
        title: 'The Midnight Library',
        author: 'Matt Haig',
        genre: 'Fantasy',
      },
    ],
  )
  vi.stubGlobal('fetch', async () => Response.json({ user: null, google: false }))
  render(
    <QueryClientProvider client={client}>
      <SessionProvider>
        <MemoryRouter>
          <ReaderProvider>
            <HomePage />
          </ReaderProvider>
        </MemoryRouter>
      </SessionProvider>
    </QueryClientProvider>,
  )
  expect(screen.getByRole('searchbox')).toBeVisible()
  expect(await screen.findByRole('link', { name: /The Midnight Library/ })).toHaveAttribute(
    'href',
    '/books/9780525559474',
  )
})
