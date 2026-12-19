import { useState, type FormEvent } from 'react'
import { Trash2 } from 'lucide-react'
import { Button, Dialog } from '../../components/Primitives'
import { useReader } from './ReaderProvider'
import { useSession } from '../auth/SessionProvider'
import { entryFor, shelves, type Shelf } from './reader'
import { bookKey, type Book } from '../catalog/catalog'
import { labels, libraryError, localDate, useOrganization } from './library'
import { Journal } from './Journal'

export function ShelfDialog({ book, close }: { book: Book; close: () => void }) {
  const { user } = useSession()
  const { reader, save, libraryPending, libraryFailed } = useReader()
  const [current] = useState(reader.books[bookKey(book)])
  const [shelf, setShelf] = useState<Shelf>(current?.shelf ?? 'Want to read')
  const [percent, setPercent] = useState(current?.progress ?? 0)
  const [page, setPage] = useState(String(current?.currentPage ?? ''))
  const [total, setTotal] = useState(String(current?.totalPages ?? ''))
  const [start, setStart] = useState(current?.startedOn ?? '')
  const [end, setEnd] = useState(current?.completedOn ?? '')
  const [favorite, setFavorite] = useState(!!current?.favorite)
  const [tags, setTags] = useState(current?.tags?.join(', ') ?? '')
  const [ids, setIds] = useState(current?.shelfIds ?? [])
  const [rating, setRating] = useState(current?.rating ?? 0)
  const [review, setReview] = useState(current?.review ?? '')
  const [journal, setJournal] = useState(false)
  const [removing, setRemoving] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const org = useOrganization()
  const waiting = shelf === 'Want to read',
    done = shelf === 'Finished'
  const pages = !!user && !!(page || total)
  const position = waiting ? 0 : done ? Number(total) : Number(page)
  const progress = entryFor(
    shelf,
    pages && Number(total) ? Math.floor((position * 100) / Number(total)) : percent,
  )
  function changeShelf(next: Shelf) {
    if (shelf === 'Finished' && next !== 'Finished' && page === total) setPage('')
    setShelf(next)
  }
  async function commit(e: FormEvent) {
    e.preventDefault()
    if (
      !removing &&
      pages &&
      (!Number(total) || (!done && !waiting && (!page || position >= Number(total))))
    ) {
      setError('Enter a total and a current page below it, or choose Completed for the last page.')
      return
    }
    const clean = tags
      .split(',')
      .map((t) => t.trim())
      .filter(Boolean)
    if (
      !removing &&
      (clean.length > 30 ||
        clean.some((t) => t.length > 40) ||
        new Set(clean.map((t) => t.toLowerCase())).size !== clean.length)
    ) {
      setError('Use up to 30 unique tags, each at most 40 characters.')
      return
    }
    setBusy(true)
    setError('')
    try {
      const entry = user
        ? {
            ...progress,
            snapshot: book,
            version: current?.version,
            startedOn: waiting ? null : start || null,
            completedOn: done ? end || null : null,
            currentPage: pages ? position : null,
            totalPages: pages ? Number(total) : null,
            favorite,
            shelfIds: ids,
            tags: clean,
            rating: rating || null,
            review,
          }
        : { ...progress, snapshot: book.workId ? book : undefined }
      await save(bookKey(book), removing ? null : entry, current?.version)
      close()
    } catch (error) {
      setError(libraryError(error))
      setBusy(false)
    }
  }
  return (
    <Dialog
      title={
        removing
          ? 'Remove book?'
          : journal
            ? 'Reading journal'
            : current
              ? 'Edit reading details'
              : 'Add to library'
      }
      onClose={close}
    >
      <p className="book-name">{book.title}</p>
      {user && current && !removing && (
        <button
          type="button"
          className="text-link"
          disabled={busy}
          onClick={() => setJournal(!journal)}
        >
          {journal ? 'Back to reading details' : 'Notes, bookmarks & sessions'}
        </button>
      )}
      {journal ? (
        <Journal bookId={bookKey(book)} total={current?.totalPages} />
      ) : (
        <form className="reader-form" onSubmit={commit}>
          {removing ? (
            <p>
              This deletes progress, notes, bookmarks, sessions, ratings and reviews for this book
              from your library.
            </p>
          ) : (
            <>
              <label>
                Reading status
                <select
                  className="field"
                  value={shelf}
                  onChange={(e) => changeShelf(e.target.value as Shelf)}
                >
                  {shelves.map((s) => (
                    <option key={s} value={s}>
                      {labels[s]}
                    </option>
                  ))}
                </select>
              </label>
              {user && (
                <label className="option">
                  <input
                    type="checkbox"
                    checked={favorite}
                    onChange={(e) => setFavorite(e.target.checked)}
                  />
                  Favorites
                </label>
              )}
              {user && (
                <div className="reader-pair">
                  <label>
                    Current page
                    <input
                      type="number"
                      className="field"
                      min="0"
                      max={Number(total) || 2147483647}
                      disabled={waiting || done}
                      value={waiting ? '0' : done ? total : page}
                      onChange={(e) => setPage(e.target.value)}
                    />
                  </label>
                  <label>
                    Total pages
                    <input
                      type="number"
                      className="field"
                      min="1"
                      max="2147483647"
                      value={total}
                      onChange={(e) => setTotal(e.target.value)}
                    />
                  </label>
                </div>
              )}
              {!waiting && (
                <label className="range">
                  Progress · {progress.progress}%
                  <input
                    type="range"
                    min="0"
                    max={done ? 100 : 99}
                    disabled={pages || done}
                    value={progress.progress}
                    onChange={(e) => setPercent(Number(e.target.value))}
                  />
                  {pages ? (
                    <button
                      type="button"
                      className="text-link"
                      onClick={() => {
                        setPercent(progress.progress)
                        setPage('')
                        setTotal('')
                      }}
                    >
                      Clear pages and use percentage
                    </button>
                  ) : (
                    !done && <small>Choose Completed for 100%.</small>
                  )}
                </label>
              )}
              {user && (
                <>
                  {!waiting && (
                    <div className="reader-pair">
                      <label>
                        Started
                        <input
                          type="date"
                          className="field"
                          max={localDate()}
                          value={start}
                          onChange={(e) => setStart(e.target.value)}
                        />
                      </label>
                      {done && (
                        <label>
                          Completed
                          <input
                            type="date"
                            className="field"
                            min={start}
                            max={localDate()}
                            value={end}
                            onChange={(e) => setEnd(e.target.value)}
                          />
                        </label>
                      )}
                    </div>
                  )}
                  <details>
                    <summary>Custom shelves & tags</summary>
                    {org.isError ? (
                      <p role="alert">Could not load shelves.</p>
                    ) : org.isPending ? (
                      <p>Loading shelves…</p>
                    ) : org.data?.shelves.length ? (
                      org.data.shelves.map((s) => (
                        <label key={s.id} className="option">
                          <input
                            type="checkbox"
                            checked={ids.includes(s.id)}
                            onChange={(e) =>
                              setIds(
                                e.target.checked ? [...ids, s.id] : ids.filter((id) => id !== s.id),
                              )
                            }
                          />
                          {s.name}
                        </label>
                      ))
                    ) : (
                      <p>Create custom shelves in My library.</p>
                    )}
                    <label>
                      Tags, separated by commas
                      <input
                        className="field"
                        value={tags}
                        placeholder="Essays, nature"
                        onChange={(e) => setTags(e.target.value)}
                      />
                    </label>
                  </details>
                  <details>
                    <summary>Rating & review{rating ? ' · ' + rating + '/5' : ''}</summary>
                    <label>
                      Rating
                      <select
                        className="field"
                        value={rating}
                        onChange={(e) => setRating(Number(e.target.value))}
                      >
                        <option value={0}>Unrated</option>
                        {[1, 2, 3, 4, 5].map((n) => (
                          <option key={n} value={n}>
                            {n} / 5
                          </option>
                        ))}
                      </select>
                    </label>
                    <label>
                      Private review
                      <textarea
                        className="field"
                        rows={4}
                        value={review}
                        maxLength={10000}
                        onChange={(e) => setReview(e.target.value)}
                      />
                    </label>
                  </details>
                </>
              )}
            </>
          )}
          {(error || libraryFailed) && (
            <p role="alert">{error || 'Library unavailable. Refresh and try again.'}</p>
          )}
          <div className="row spread">
            {removing ? (
              <Button className="secondary" onClick={() => setRemoving(false)}>
                Cancel
              </Button>
            ) : current ? (
              <button
                type="button"
                className="text-link danger"
                disabled={busy}
                onClick={() => setRemoving(true)}
              >
                <Trash2 size={16} />
                Remove
              </button>
            ) : (
              <span />
            )}
            <Button type="submit" disabled={busy || libraryPending || libraryFailed}>
              {removing ? 'Remove book' : current ? 'Save changes' : 'Add to library'}
            </Button>
          </div>
        </form>
      )}
    </Dialog>
  )
}
