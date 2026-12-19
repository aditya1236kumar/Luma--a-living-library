import { afterEach, expect, it, vi } from 'vitest'
import { readFileSync, existsSync } from 'node:fs'
import { findBooks, loadCatalog } from './catalog'

afterEach(() => {
  vi.unstubAllGlobals()
})

it('filters the published collection without inventing results or changing curated order', async () => {
  const body = readFileSync('public/catalog.json', 'utf8')
  vi.stubGlobal('fetch', async () => new Response(body))
  const books = await loadCatalog({ signal: new AbortController().signal })
  const initial = books.map((b) => b.isbn)
  expect(books.every((b) => existsSync('public/covers/' + b.isbn + '.jpg'))).toBe(true)
  expect(findBooks(books, ' MURAKAMI  norwegian ', 'Fiction', 'title').map((b) => b.title)).toEqual(
    ['Norwegian Wood'],
  )
  expect(findBooks(books, 'Dune', 'Memoir', 'newest')).toEqual([])
  expect(findBooks(books, 'zz-no-such-title', '', '')).toEqual([])
  expect(books.map((b) => b.isbn)).toEqual(initial)
})

it('rejects malformed records instead of presenting an empty shelf', async () => {
  vi.stubGlobal('fetch', async () => Response.json([{ isbn: 23 }]))
  await expect(loadCatalog({ signal: new AbortController().signal })).rejects.toThrow(
    'Invalid catalog',
  )
})
