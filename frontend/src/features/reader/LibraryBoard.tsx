import { useDeferredValue, useMemo, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router-dom'
import { Library, LayoutGrid, List, SlidersHorizontal, Heart } from 'lucide-react'
import { Button, Empty, Select } from '../../components/Primitives'
import { BookGrid, Cover, SaveBook } from '../catalog/Books'
import { bookKey, bookPath, type Book } from '../catalog/catalog'
import { useSession } from '../auth/SessionProvider'
import { api } from '../auth/client'
import { useReader } from './ReaderProvider'
import { shelves } from './reader'
import { labels, libraryError, optimistic, useOrganization, type Organization } from './library'
import { ShelfManager } from './ShelfManager'

export function LibraryBoard({ books }: { books: Book[] }) {
  const { reader } = useReader()
  const { user } = useSession()
  const org = useOrganization()
  const client = useQueryClient()
  const [params, setParams] = useSearchParams()
  const current = params.get('shelf') ?? 'All books'
  const [query, setQuery] = useState('')
  const [tag, setTag] = useState('')
  const [manage, setManage] = useState(false)
  const [guestView, setGuestView] = useState<Organization['view']>('GRID')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const view = user ? (org.data?.view ?? 'GRID') : guestView
  const entry = (book: Book) => reader.books[bookKey(book)]
  const saved = books.filter((b) => entry(b))
  const tags = [
    ...new Set(saved.flatMap((b) => entry(b).tags ?? []).map((t) => t.toLowerCase())),
  ].sort()
  const choices = [
    { id: 'All books', name: 'All books' },
    ...shelves.map((s) => ({ id: s, name: labels[s] })),
    ...(user ? [{ id: 'Favorites', name: 'Favorites' }, ...(org.data?.shelves ?? [])] : []),
  ]
  const active = choices.find((c) => c.id === current) ?? choices[0]
  function matches(b: Book, id: string) {
    const item = entry(b)
    return (
      id === 'All books' ||
      item.shelf === id ||
      (id === 'Favorites' && item.favorite) ||
      item.shelfIds?.includes(id)
    )
  }
  const term = useDeferredValue(query.trim().toLowerCase())
  const searchable = useMemo(
    () =>
      new Map(
        books.map((b) => [
          bookKey(b),
          [b.title, b.author, b.isbn, ...(reader.books[bookKey(b)]?.tags ?? [])]
            .join(' ')
            .toLowerCase(),
        ]),
      ),
    [books, reader.books],
  )
  const results = saved.filter(
    (b) =>
      matches(b, active.id) &&
      (!tag || entry(b).tags?.some((t) => t.toLowerCase() === tag)) &&
      (!term || searchable.get(bookKey(b))?.includes(term)),
  )
  const page = Math.min(
    Math.max(0, Number.parseInt(params.get('page') ?? '0') || 0),
    Math.max(0, Math.ceil(results.length / 24) - 1),
  )
  const shown = results.slice(page * 24, (page + 1) * 24)
  function choose(shelf: string, index = 0) {
    setParams({
      ...(shelf === 'All books' ? {} : { shelf }),
      ...(index ? { page: String(index) } : {}),
    })
  }
  async function switchView(next: Organization['view']) {
    if (!user) {
      setGuestView(next)
      return
    }
    setBusy(true)
    setError('')
    try {
      await optimistic<Organization>(
        client,
        org.key,
        (before) => ({ ...before, view: next }),
        () => api('/me/library/organization/view?view=' + next, 'PUT'),
      )
    } catch (e) {
      setError(libraryError(e))
    } finally {
      setBusy(false)
    }
  }
  return (
    <div className="library-board">
      <aside aria-label="My shelves">
        <div className="shelf-options">
          {choices.map((c) => (
            <button
              className="shelf-filter"
              aria-pressed={active.id === c.id}
              key={c.id}
              onClick={() => choose(c.id)}
            >
              <span>{c.name}</span>
              <small>{saved.filter((b) => matches(b, c.id)).length}</small>
            </button>
          ))}
        </div>
        {user ? (
          <button
            className="text-link manage-shelves"
            disabled={!org.data}
            onClick={() => setManage(true)}
          >
            <SlidersHorizontal size={16} />
            Manage shelves
          </button>
        ) : (
          <Link className="text-link manage-shelves" to="/login">
            Sign in for custom shelves
          </Link>
        )}
        {user && org.isError && (
          <Button onClick={() => void org.refetch()}>Retry loading shelves</Button>
        )}
      </aside>
      <section aria-label="Saved books">
        <div className="library-toolbar">
          <input
            type="search"
            className="field"
            value={query}
            aria-label="Search my library"
            placeholder="Search my library"
            onChange={(e) => {
              setQuery(e.target.value)
              if (page) choose(active.id)
            }}
          />
          {user && (
            <Select
              label="Filter by tag"
              value={tag}
              onChange={(e) => {
                setTag(e.target.value)
                choose(active.id)
              }}
            >
              <option value="">All tags</option>
              {[...new Set([...tags, ...(tag ? [tag] : [])])].map((t) => (
                <option key={t}>{t}</option>
              ))}
            </Select>
          )}
          <div className="view-toggle">
            {(['GRID', 'LIST'] as const).map((v) => (
              <button
                className="icon"
                key={v}
                aria-label={v === 'GRID' ? 'Grid view' : 'List view'}
                aria-pressed={v === view}
                disabled={busy || (!!user && !org.data)}
                onClick={() => void switchView(v)}
              >
                {v === 'GRID' ? <LayoutGrid size={19} /> : <List size={20} />}
              </button>
            ))}
          </div>
        </div>
        {error && <p role="alert">{error}</p>}
        <div className="row spread library-title">
          <h2>{active.name}</h2>
          <span className="muted" role="status">
            {results.length} {results.length === 1 ? 'book' : 'books'}
          </span>
        </div>
        {!results.length ? (
          <Empty
            icon={Library}
            title={
              query || tag
                ? 'No matching books'
                : saved.length
                  ? 'This shelf is empty'
                  : 'Your library awaits'
            }
          >
            {query || tag ? (
              <Button
                onClick={() => {
                  setTag('')
                  setQuery('')
                }}
              >
                Clear filters
              </Button>
            ) : (
              <>
                <p>Use the bookmark on a book to choose its shelves.</p>
                <Link className="btn" to="/explore">
                  Explore books
                </Link>
              </>
            )}
          </Empty>
        ) : view === 'GRID' ? (
          <BookGrid books={shown} progress />
        ) : (
          shown.map((b) => {
            const item = entry(b)
            return (
              <article key={bookKey(b)} className="library-line">
                <Link to={bookPath(b)}>
                  <Cover book={b} />
                  <div>
                    <h3>{b.title}</h3>
                    <p>{b.author}</p>
                    <small>{item.tags?.join(' · ')}</small>
                  </div>
                </Link>
                <div>
                  <span>
                    {item.favorite && <Heart size={15} fill="currentColor" aria-label="Favorite" />}{' '}
                    {labels[item.shelf]}
                  </span>
                  <p>
                    {item.progress}%{' '}
                    {item.totalPages ? ` · p. ${item.currentPage}/${item.totalPages}` : ''}
                    {item.rating ? ` · ★ ${item.rating}` : ''}
                  </p>
                </div>
                <SaveBook book={b} compact />
              </article>
            )
          })
        )}
        {results.length > 24 && (
          <div className="row spread library-pages">
            <Button disabled={!page} onClick={() => choose(active.id, page - 1)}>
              Previous
            </Button>
            <span>
              {page + 1} / {Math.ceil(results.length / 24)}
            </span>
            <Button
              disabled={(page + 1) * 24 >= results.length}
              onClick={() => choose(active.id, page + 1)}
            >
              Next
            </Button>
          </div>
        )}
      </section>
      {manage && (
        <ShelfManager
          close={() => setManage(false)}
          deleted={(id) => {
            if (current === id) choose('All books')
          }}
        />
      )}
    </div>
  )
}
