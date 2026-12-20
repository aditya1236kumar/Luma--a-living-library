import { useQuery } from '@tanstack/react-query'

export type Book = {
  subjects?: string[]
  authors?: string[]
  workId?: string
  selectedIsbn?: string
  coverId?: number | null
  isbn: string
  title: string
  author: string
  year: number | null
  genre: string
  summary: string
}

export function bookKey(book: Book) {
  return book.workId || book.isbn
}
export function bookPath(book: Book) {
  return book.workId
    ? '/books/openlibrary/' + book.workId + (book.selectedIsbn ? '?isbn=' + book.selectedIsbn : '')
    : '/books/' + book.isbn
}
function isBook(item: unknown): item is Book {
  if (!item || typeof item !== 'object') return false
  const book = item as Partial<Book>
  return (
    typeof book.isbn === 'string' &&
    /^\d{13}$/.test(book.isbn) &&
    [book.author, book.title, book.genre, book.summary].every(
      (field) => typeof field === 'string' && field.trim(),
    ) &&
    (book.year === null || Number.isInteger(book.year))
  )
}

export async function loadCatalog({ signal }: { signal: AbortSignal }): Promise<Book[]> {
  const response = await fetch('/catalog.json', { signal })
  if (!response.ok) throw new Error('Catalog unavailable')
  const items: unknown = await response.json()
  if (
    !Array.isArray(items) ||
    !items.every(isBook) ||
    new Set(items.map((item) => item.isbn)).size !== items.length
  )
    throw new Error('Invalid catalog')
  return items
}

export function useCatalog() {
  return useQuery({
    queryKey: ['catalog'],
    queryFn: loadCatalog,
    staleTime: Infinity,
    retry: false,
  })
}

export function findBooks(books: Book[], query: string, genre: string, order: string) {
  const terms = query.toLowerCase().trim().split(/\s+/)
  const matches = books.filter((b) => {
    const text = [b.title, b.author, b.genre, b.isbn].join(' ').toLowerCase()
    return (!genre || b.genre === genre) && terms.every((word) => text.includes(word))
  })
  if (order === 'title') matches.sort((a, b) => a.title.localeCompare(b.title, 'en'))
  if (order === 'newest') matches.sort((a, b) => (b.year ?? 0) - (a.year ?? 0))
  return matches
}
