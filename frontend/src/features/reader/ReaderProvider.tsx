import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { libraryError, optimistic, payload, statuses, type Row } from './library'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useSession } from '../auth/SessionProvider'
import { api } from '../auth/client'
import { shelves, type Entry } from './reader'
import { Check, X } from 'lucide-react'
import { readLocal, readerKey, type Reader } from './reader'

type ReaderContextValue = {
  reader: Reader
  save: (isbn: string, entry: Entry | null, observedVersion?: number) => Promise<void>
  libraryPending: boolean
  libraryFailed: boolean
  update: (changes: Partial<Reader>, message?: string) => void
}
const ReaderContext = createContext<ReaderContextValue | null>(null)

export function useReader() {
  const value = useContext(ReaderContext)
  if (!value) throw new Error('Missing reader provider')
  return value
}

export function ReaderProvider({ children }: { children: ReactNode }) {
  const { user, pending } = useSession()
  const [guest, setGuest] = useState(readLocal)
  const client = useQueryClient()
  const queryKey = ['private', user?.id, 'library']
  const library = useQuery({
    queryKey,
    enabled: !!user,
    retry: false,
    gcTime: 0,
    queryFn: async ({ signal }) => {
      const rows: Row[] = []
      for (let page = 0; ; page++) {
        const slice = await api<Row[]>('/me/library?page=' + page, 'GET', undefined, signal)
        rows.push(...slice)
        if (slice.length < 100) return rows
      }
    },
  })
  const books: Reader['books'] = {}
  if (user && !library.isError)
    for (const row of library.data ?? []) {
      const { workId, title, author, year, coverId, isbn, status, percent, ...details } = row
      const entry: Entry = {
        ...details,
        shelf: shelves[statuses.indexOf(status)],
        progress: percent,
      }
      if (workId || isbn) {
        entry.snapshot = {
          workId: workId || undefined,
          isbn: isbn ?? '',
          author: author || 'Unknown author',
          year,
          title,
          coverId,
          genre: '',
          summary: '',
        }
        books[workId || isbn!] = entry
        if (workId && isbn) books[isbn] = { ...entry, snapshot: undefined }
      }
    }
  const reader = user ? { ...guest, name: user.displayName, books } : guest
  async function save(isbn: string, entry: Entry | null, observedVersion?: number) {
    const message = entry ? 'Reading details saved' : 'Removed from your library'
    if (!user) {
      const updated = { ...guest.books }
      if (entry) updated[isbn] = entry
      else delete updated[isbn]
      update({ books: updated }, message)
      return
    }
    const path = '/me/library/' + isbn
    const version = entry ? entry.version : observedVersion
    const body = entry ? payload(entry) : null
    try {
      await optimistic<Row[]>(
        client,
        queryKey,
        (rows) => {
          const previous = rows.find((r) => r.isbn === isbn || r.workId === isbn)
          const rest = rows.filter((r) => r !== previous)
          if (!body || !entry?.snapshot) return rest
          const b = entry.snapshot
          const next = {
            ...body,
            title: b.title,
            author: b.author,
            year: b.year,
            coverId: b.coverId ?? null,
            isbn: previous?.isbn ?? (b.isbn || null),
            workId: previous?.workId ?? b.workId,
          }
          return previous ? rows.map((r) => (r === previous ? next : r)) : [next, ...rest]
        },
        () => (body ? api(path, 'PUT', body) : api(path + '?version=' + version, 'DELETE')),
      )
    } catch (e) {
      setNotice({ text: libraryError(e), error: true })
      throw e
    }
    setNotice({ text: message, error: false })
  }
  const [notice, setNotice] = useState<{ text: string; error: boolean } | null>(null)
  useEffect(() => {
    if (!notice) return
    const timeout = setTimeout(() => setNotice(null), 5000)
    return () => clearTimeout(timeout)
  }, [notice])
  function update(changes: Partial<Reader>, message?: string) {
    const next = { ...guest, ...changes }
    setGuest(next)
    try {
      localStorage.setItem(readerKey, JSON.stringify(next))
      if (message) setNotice({ text: message, error: false })
    } catch {
      setNotice({
        text: 'Storage is unavailable. Changes will last until you reload.',
        error: true,
      })
    }
  }
  return (
    <ReaderContext.Provider
      value={{
        reader,
        update,
        save,
        libraryPending: pending || (!!user && library.isPending),
        libraryFailed: !!user && library.isError,
      }}
    >
      <div
        className="app"
        data-theme={reader.theme}
        data-motion={reader.reducedMotion ? 'reduce' : 'auto'}
      >
        {children}
        <div role="status" aria-live="polite">
          {notice && (
            <div className="toast">
              {!notice.error && <Check />}
              {notice.text}
              <button
                className="icon"
                onClick={() => setNotice(null)}
                aria-label="Dismiss notification"
              >
                <X />
              </button>
            </div>
          )}
        </div>
      </div>
    </ReaderContext.Provider>
  )
}
