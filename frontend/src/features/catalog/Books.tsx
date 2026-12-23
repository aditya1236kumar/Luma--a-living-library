import { labels } from '../reader/library'
import { useSession } from '../auth/SessionProvider'
import { lazy, Suspense, useState, useRef, useEffect, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { ArrowRight, ArrowLeft, Bookmark, BookOpen, CloudOff } from 'lucide-react'
import { Button, Empty } from '../../components/Primitives'
import { useReader } from '../reader/ReaderProvider'
import { bookKey, bookPath, useCatalog, type Book } from './catalog'

const ShelfDialog = lazy(() =>
  import('../reader/ShelfDialog').then((m) => ({ default: m.ShelfDialog })),
)

export function Catalog({
  children,
  library = false,
}: {
  library?: boolean
  children: (books: Book[]) => ReactNode
}) {
  const { reader } = useReader()
  const { user } = useSession()
  const { data, isPending, isError, refetch } = useCatalog()
  if (library && user) {
    return children(Object.values(reader.books).flatMap((e) => (e.snapshot ? [e.snapshot] : [])))
  }
  if (isPending)
    return (
      <div className="grid-books" role="status">
        <span className="sr-only">Loading books</span>
        {Array.from({ length: 6 }, (_, i) => (
          <div key={i} className="skeleton" />
        ))}
      </div>
    )
  if (isError)
    return (
      <Empty icon={CloudOff} title="The shelf didn’t load">
        <p>Check your connection and try loading the collection again.</p>
        <Button onClick={() => void refetch()}>Try again</Button>
      </Empty>
    )
  if (!data.length)
    return (
      <Empty icon={BookOpen} title="The collection is empty">
        <p>There are no books to browse right now.</p>
      </Empty>
    )
  if (!library) return children(data)
  const saved = Object.values(reader.books).flatMap((entry) =>
    entry.snapshot ? [entry.snapshot] : [],
  )
  const aliases = new Set(saved.map((book) => book.isbn))
  return children([...saved, ...data.filter((book) => !aliases.has(book.isbn))])
}

export function initialCoverCount() {
  return Number(getComputedStyle(document.documentElement).getPropertyValue('--book-columns')) || 2
}

export function curatedCover(isbn: string) {
  return '/covers/' + isbn + '.jpg'
}

export function Cover({ book, eager = false }: { book: Book; eager?: boolean }) {
  const [missing, setMissing] = useState(false)
  const source = book.workId
    ? book.coverId && Number.isInteger(book.coverId)
      ? 'https://covers.openlibrary.org/b/id/' + book.coverId + '-M.jpg?default=false'
      : null
    : curatedCover(book.isbn)
  return (
    <div className="cover">
      {missing || !source ? (
        <span aria-hidden="true">{book.title}</span>
      ) : (
        <img
          alt=""
          width="300"
          height="450"
          src={source}
          loading={eager ? 'eager' : 'lazy'}
          decoding="async"
          fetchPriority={eager ? 'auto' : 'low'}
          referrerPolicy="no-referrer"
          onError={() => setMissing(true)}
        />
      )}
    </div>
  )
}

export function SaveBook({ book, compact = false }: { book: Book; compact?: boolean }) {
  const { reader, libraryPending, libraryFailed } = useReader()
  const { user } = useSession()
  const owner = user?.id ?? 'guest'
  const [open, setOpen] = useState<string>()
  const saved = reader.books[bookKey(book)]
  const label = saved ? 'Edit reading details' : 'Add to library'
  return (
    <>
      <button
        type="button"
        className={compact ? 'save icon' : 'btn'}
        aria-label={`${label} · ${book.title}`}
        disabled={libraryPending || libraryFailed}
        title={label}
        onClick={() => setOpen(owner)}
      >
        <Bookmark size={compact ? 19 : 18} fill={saved ? 'currentColor' : 'none'} />
        {!compact && label}
      </button>
      {open === owner && (
        <Suspense fallback={<span role="status">Opening…</span>}>
          <ShelfDialog book={book} close={() => setOpen(undefined)} />
        </Suspense>
      )}
    </>
  )
}

export function BookCard({
  book,
  showProgress = false,
  eager = false,
}: {
  book: Book
  showProgress?: boolean
  eager?: boolean
}) {
  const { reader } = useReader()
  const entry = reader.books[bookKey(book)]
  return (
    <article className="book-card">
      <Link to={bookPath(book)}>
        <Cover book={book} eager={eager} />
        <h3>{book.title}</h3>
        <p>{book.author}</p>
      </Link>
      <SaveBook book={book} compact />
      {showProgress && entry && (
        <div className="progress">
          <span>
            {entry.favorite ? '♥ ' : ''}
            {labels[entry.shelf]}
            {entry.shelf !== 'Want to read' && ` · ${entry.progress}%`}
            {entry.rating ? ` · ★ ${entry.rating}` : ''}
          </span>
          {entry.shelf === 'Reading' && (
            <progress aria-label={book.title} value={entry.progress} max="100" />
          )}
        </div>
      )}
    </article>
  )
}

export function BookGrid({
  books,
  progress = false,
  eagerCount = 0,
}: {
  books: Book[]
  progress?: boolean
  eagerCount?: number
}) {
  return (
    <div className="grid-books">
      {books.map((book, index) => (
        <BookCard
          key={bookKey(book)}
          book={book}
          showProgress={progress}
          eager={index < eagerCount}
        />
      ))}
    </div>
  )
}

export function Shelf({
  title,
  books,
  eagerCount = 0,
}: {
  title: string
  books: Book[]
  eagerCount?: number
}) {
  const shelf = useRef<HTMLDivElement>(null)
  const [ends, setEnds] = useState({ first: true, last: false })
  useEffect(() => {
    const el = shelf.current!
    function update() {
      setEnds({
        first: el.scrollLeft < 3,
        last: el.scrollLeft + el.clientWidth >= el.scrollWidth - 3,
      })
    }
    const observer = new ResizeObserver(update)
    observer.observe(el)
    el.addEventListener('scroll', update)
    return () => {
      observer.disconnect()
      el.removeEventListener('scroll', update)
    }
  }, [books])
  function move(direction: number) {
    const el = shelf.current!
    const first = el.children[0] as HTMLElement,
      second = el.children[1] as HTMLElement
    if (second) el.scrollBy({ left: direction * (second.offsetLeft - first.offsetLeft) * 2 })
  }
  return (
    <section className="shelf" aria-label={title}>
      <div className="shelf-heading row spread">
        <h2>{title}</h2>
        <div className="row">
          <Link className="text-link view-all" to="/collection">
            Full collection <ArrowRight size={16} />
          </Link>
          <button
            className="circle icon"
            aria-label="Previous books"
            onClick={() => move(-1)}
            disabled={ends.first}
          >
            <ArrowLeft size={18} />
          </button>
          <button
            className="circle icon"
            aria-label="Next books"
            onClick={() => move(1)}
            disabled={ends.last}
          >
            <ArrowRight size={18} />
          </button>
        </div>
      </div>
      <div className="rail" ref={shelf}>
        {books.map((b, index) => (
          <BookCard book={b} key={bookKey(b)} eager={index < eagerCount} />
        ))}
      </div>
    </section>
  )
}
