import type { Details } from './library'
import type { Book } from '../catalog/catalog'
export const shelves = ['Want to read', 'Reading', 'Finished', 'On Hold', 'Dropped'] as const
export type Shelf = (typeof shelves)[number]
export type Entry = Details & { snapshot?: Book; shelf: Shelf; progress: number }
export type Reader = {
  books: Record<string, Entry>
  name: string
  theme: 'light' | 'dark'
  reducedMotion: boolean
}
export const readerKey = 'luma.reader.v1'
export const defaults: Reader = { books: {}, name: '', theme: 'light', reducedMotion: false }

export function entryFor(shelf: Shelf, value: number): Entry {
  return {
    shelf,
    progress:
      shelf === 'Finished'
        ? 100
        : shelf === 'Want to read'
          ? 0
          : Math.min(99, Math.max(0, Math.round(value))),
  }
}

export function readLocal(): Reader {
  try {
    const saved = JSON.parse(localStorage.getItem(readerKey) ?? 'null')
    if (!saved) return defaults
    const books: Reader['books'] = {}
    for (const [id, item] of Object.entries<Entry>(saved.books ?? {})) {
      if (!shelves.includes(item?.shelf) || !Number.isFinite(item.progress)) continue
      const entry = entryFor(item.shelf, item.progress)
      if (/^\d{13}$/.test(id)) books[id] = entry
      else if (
        /^OL[0-9]{1,15}W$/.test(id) &&
        item.snapshot?.workId === id &&
        typeof item.snapshot.title === 'string' &&
        typeof item.snapshot.author === 'string'
      ) {
        const b = item.snapshot
        books[id] = {
          ...entry,
          snapshot: {
            title: b.title,
            author: b.author,
            workId: id,
            coverId: Number.isInteger(b.coverId) ? b.coverId : null,
            genre: '',
            summary: '',
            year: Number.isInteger(b.year) ? b.year : null,
            isbn: typeof b.isbn === 'string' && /^\d{13}$/.test(b.isbn) ? b.isbn : '',
          },
        }
      }
    }
    return {
      books,
      name: typeof saved.name === 'string' ? saved.name.slice(0, 40) : '',
      theme: saved.theme === 'dark' ? 'dark' : 'light',
      reducedMotion: saved.reducedMotion === true,
    }
  } catch {
    return defaults
  }
}
