import { afterEach, expect, it, vi } from 'vitest'
import { entryFor, readLocal, defaults } from './reader'

afterEach(() => {
  vi.unstubAllGlobals()
})
it('keeps shelf status consistent when moving a book between shelves', () => {
  expect(entryFor('Reading', 56).progress).toBe(56)
  expect(entryFor('Want to read', 56).progress).toBe(0)
  expect(entryFor('Finished', 56).progress).toBe(100)
})
it('ignores invalid saved entries and preserves a valid reading record', () => {
  const books = {
    '9781400031702': { shelf: 'Reading', progress: 41 },
    '9780375704024': { shelf: 'unknown', progress: 100 },
  }
  vi.stubGlobal('localStorage', { getItem: () => JSON.stringify({ books }) })
  expect(readLocal().books).toEqual({ '9781400031702': books['9781400031702'] })
})
it('opens the library when browser storage is blocked', () => {
  vi.stubGlobal('localStorage', {
    getItem: () => {
      throw new Error('Storage disabled')
    },
  })
  expect(readLocal()).toEqual(defaults)
})
