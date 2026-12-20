import { it, expect, vi, afterEach } from 'vitest'
import { countLabel, discover, readingUrl, searchParams, type Page } from './discovery'
import { readLocal } from '../reader/reader'
afterEach(() => vi.unstubAllGlobals())
it('retains exact, estimated and unavailable provider totals', () => {
  const page: Page = {
    books: [],
    returned: 2,
    total: 73,
    totalRelation: 'exact',
    page: 1,
    limit: 2,
    hasNext: true,
  }
  expect(countLabel(page)).toBe('2 shown of 73')
  expect(countLabel({ ...page, totalRelation: 'estimated' })).toContain('about 73')
  expect(countLabel({ ...page, total: null, totalRelation: 'unknown' })).toContain(
    'Total unavailable',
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
