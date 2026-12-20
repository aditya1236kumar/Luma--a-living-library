// @vitest-environment jsdom
import '@testing-library/jest-dom/vitest'
import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import { ask, type Message } from './research'
import { Turn } from './Turn'

const answer: Message = {
  id: 'answer',
  role: 'ASSISTANT',
  task: 'ASK',
  text: 'Rowan counted 47 nests [1].',
  outcome: 'PARTIAL',
  model: 'fixture',
  elapsedMs: 50,
  inputTokens: 0,
  citations: [
    {
      reference: 1,
      documentId: 'doc',
      chunkId: 'chunk',
      label: 'Survey',
      page: 4,
      excerpt: 'Rowan counted 47 nests.',
      similarity: 0.9,
    },
  ],
}
afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

it.each(['INSUFFICIENT', 'UNVERIFIED'])(
  'withholds claims and buttons for %s evidence',
  (outcome) => {
    render(<Turn message={{ ...answer, outcome }} />)
    expect(screen.getByText('No verified answer')).toBeVisible()
    expect(screen.queryByText(/Rowan/)).not.toBeInTheDocument()
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  },
)

it('only activates verified references and warns about omitted statements', () => {
  render(<Turn message={{ ...answer, text: answer.text + ' [9]' }} />)
  expect(screen.getByRole('button', { name: 'Read source 1, Survey, page 4' })).toBeEnabled()
  expect(screen.queryByRole('button', { name: /source 9/i })).toBeNull()
  expect(screen.getByText(/Some statements were removed/)).toBeVisible()
  expect(screen.getByText(/0 input tokens/)).toBeVisible()
})

it('keeps question markup inert without turning bracketed numbers into citations', () => {
  render(<Turn message={{ ...answer, role: 'USER', text: '<img src="fixture"> [1]' }} />)
  expect(screen.getByText('<img src="fixture"> [1]')).toBeVisible()
  expect(screen.queryByRole('img')).toBeNull()
  expect(screen.queryByRole('button')).toBeNull()
})

it('signals session loss on a forbidden stream and sends no unverified text', async () => {
  const fetcher = vi
    .fn()
    .mockResolvedValueOnce(Response.json({ token: 'fixture' }))
    .mockResolvedValueOnce(Response.json({ detail: 'Access denied' }, { status: 403 }))
  vi.stubGlobal('fetch', fetcher)
  const check = vi.fn()
  window.addEventListener('luma-session-check', check)
  const append = vi.fn()
  try {
    await expect(
      ask(
        { task: 'ASK', question: 'How many?', documents: ['doc'] },
        append,
        new AbortController().signal,
      ),
    ).rejects.toMatchObject({ status: 403, message: 'Access denied' })
    expect(check).toHaveBeenCalledOnce()
    expect(append).not.toHaveBeenCalled()
    expect(fetcher.mock.calls[1][1]).toMatchObject({
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'X-CSRF-TOKEN': 'fixture' },
    })
  } finally {
    window.removeEventListener('luma-session-check', check)
  }
})
