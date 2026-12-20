// @vitest-environment jsdom
import '@testing-library/jest-dom/vitest'
import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { SearchBox } from './SearchBox'

function Location() {
  const location = useLocation()
  return <output aria-label="destination">{location.pathname + location.search}</output>
}

function setup(params = '', local = false) {
  const fetcher = vi.fn()
  vi.stubGlobal('fetch', fetcher)
  const user = userEvent.setup()
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter>
        <SearchBox params={new URLSearchParams(params)} local={local} />
        <Location />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return { fetcher, user, input: screen.getByRole('searchbox') }
}

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

it('keeps filters and discards stale page numbers on keyboard submission', async () => {
  const { user, input, fetcher } = setup('field=author&language=eng&page=4')
  await user.type(input, '  Li {Enter}')
  expect(screen.getByLabelText('destination')).toHaveTextContent(
    '/explore?field=author&language=eng&q=Li',
  )
  expect(fetcher).not.toHaveBeenCalled()
})

it('does not expose a collection query to the external catalog', async () => {
  const { user, input, fetcher } = setup('', true)
  await user.type(input, 'Orchard')
  await new Promise((resolve) => setTimeout(resolve, 450))
  await user.keyboard('{Enter}')
  expect(fetcher).not.toHaveBeenCalled()
  expect(screen.getByLabelText('destination')).toHaveTextContent('/collection?q=Orchard')
})

it('aborts superseded suggestions and dismisses the new results without moving focus', async () => {
  const { user, input, fetcher } = setup()
  fetcher.mockImplementationOnce(() => new Promise(() => {}))
  fetcher.mockResolvedValueOnce(
    Response.json({
      provider: 'openlibrary',
      cached: false,
      data: { books: [{ id: 'OL1W', title: 'Orchard', authors: [] }] },
    }),
  )
  await user.type(input, 'Orch')
  await screen.findByText(/Finding suggestions/, {}, { timeout: 3000 })
  await user.type(input, 'ard')
  const item = await screen.findByRole('link', { name: /Orchard/ }, { timeout: 3000 })
  expect(item).toHaveAttribute('href', '/books/openlibrary/OL1W')
  expect(fetcher.mock.calls[0][1].signal.aborted).toBe(true)
  expect(fetcher).toHaveBeenCalledTimes(2)
  await user.keyboard('{Escape}')
  expect(item).not.toBeInTheDocument()
  expect(input).toHaveFocus()
})

it('keeps search usable when the upstream is unavailable', async () => {
  const { user, input, fetcher } = setup()
  fetcher.mockResolvedValue(Response.json({ detail: 'upstream error' }, { status: 503 }))
  await user.type(input, 'Forest')
  await screen.findByText(/Suggestions unavailable/, {}, { timeout: 3000 })
  expect(screen.queryByRole('link')).toBeNull()
  await user.keyboard('{Enter}')
  expect(screen.getByLabelText('destination')).toHaveTextContent('/explore?q=Forest')
})
