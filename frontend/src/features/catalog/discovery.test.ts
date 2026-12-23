import { it, expect, vi, afterEach } from 'vitest'
import { countLabel, discover, readingUrl, searchParams, type Page } from './discovery'
import { readLocal } from '../reader/reader'
afterEach(() => vi.unstubAllGlobals())
const results: Page = {
  books: [],
  returned: 12,
  total: 29,
  totalRelation: 'exact',
  page: 1,
  limit: 12,
  hasNext: true,
}
it('advances the result range and stops at the last book returned', () => {
  expect(countLabel(results)).toBe('Results 1–12 of 29')
  expect(countLabel({ ...results, page: 2 })).toBe('Results 13–24 of 29')
  expect(countLabel({ ...results, page: 3, returned: 5, hasNext: false })).toBe(
    'Results 25–29 of 29',
  )
})
it('handles a single result and an empty page without invalid ranges', () => {
  const last = { ...results, total: 25, hasNext: false }
  expect(countLabel({ ...last, page: 3, returned: 1 })).toBe('Result 25 of 25')
  expect(countLabel({ ...last, page: 4, returned: 0 })).toBe('0 shown of 25')
})
it('retains estimated and unavailable provider totals on later pages', () => {
  const page = { ...results, page: 2 }
  expect(countLabel({ ...page, totalRelation: 'estimated' })).toBe('Results 13–24 of about 29')
  expect(countLabel({ ...page, total: null, totalRelation: 'unknown' })).toBe(
    'Results 13–24 · Total unavailable',
  )
})
it('passes the cancellation signal and never substitutes curated books for failures', async () => {
  const controller = new AbortController()
  const request = vi.fn().mockResolvedValue(Response.json({ detail: 'Timeout' }, { status: 504 }))
  vi.stubGlobal('fetch', request)
  await expect(discover('books?q=a', controller.signal)).rejects.toThrow('Timeout')
  controller.abort()
  expect(request.mock.calls[0][1].signal.aborted).toBe(true)
})
it('separates editions, filters and external reading links from untrusted input', () => {
  expect(readingUrl('../elsewhere')).toBeNull()
  expect(readingUrl('work_1')).toBe('https://archive.org/details/work_1')
  expect(searchParams(new URLSearchParams('q=Dune&language=eng&page=2&url=oops')).toString()).toBe(
    'q=Dune&language=eng&page=2',
  )
})
it('preserves a saved work without an ISBN when reloading guest storage', () => {
  const entry = {
    shelf: 'Reading',
    progress: 45,
    snapshot: { title: 'Fixture', author: 'Example', workId: 'OL1W' },
  }
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ books: { OL1W: entry, invalid: entry } }),
  })
  expect(readLocal().books.OL1W.snapshot?.title).toBe('Fixture')
  expect(readLocal().books.invalid).toBeUndefined()
})
