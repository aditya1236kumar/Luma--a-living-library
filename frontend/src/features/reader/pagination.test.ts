import { expect, it, vi } from 'vitest'
import { libraryScope, loadLibrary } from './pagination'
import type { Row } from './library'

it('loads the right saved books for route aliases and skips unrelated pages', () => {
  expect(libraryScope('/')).toBe('editions')
  expect(libraryScope('/Collection/')).toBe('editions')
  expect(libraryScope('/books/9780441172719/')).toBe('editions')
  expect(libraryScope('/books/openlibrary/OL1W')).toBe('all')
  expect(libraryScope('/LIBRARY/')).toBe('all')
  expect(libraryScope('/profile')).toBe('none')
})

function batch(cursor?: string) {
  return Array.from({ length: 100 }, (_, i) => ({
    title: 'Fixture ' + i,
    status: 'READING',
    percent: 5,
    isbn: null,
    year: null,
    coverId: null,
    cursor,
  })) satisfies Row[]
}

it('keeps the edition scope and uses the last stable cursor without overlapping pages', async () => {
  const read = vi.fn().mockResolvedValueOnce(batch('last')).mockResolvedValueOnce([])
  expect(await loadLibrary(true, read)).toHaveLength(100)
  expect(read.mock.calls.map(([url]) => url)).toEqual([
    '/me/library?editionsOnly=true&page=0',
    '/me/library?editionsOnly=true&after=last',
  ])
})
it('retains old page support and rejects repeated cursors', async () => {
  const read = vi.fn().mockResolvedValueOnce(batch()).mockResolvedValueOnce([])
  await loadLibrary(false, read)
  expect(read.mock.calls[1][0]).toBe('/me/library?page=1')
  await expect(loadLibrary(false, async () => batch('same'))).rejects.toThrow('advance')
})
