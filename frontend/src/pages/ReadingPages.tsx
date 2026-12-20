import { LibraryBoard } from '../features/reader/LibraryBoard'
import { labels } from '../features/reader/library'
import { bookKey } from '../features/catalog/catalog'
import { Link } from 'react-router-dom'
import { ArrowRight, BookOpen, ChartNoAxesColumn } from 'lucide-react'
import { Empty, Heading } from '../components/Primitives'
import { BookGrid, Catalog } from '../features/catalog/Books'
import { useSession } from '../features/auth/SessionProvider'
import { useReader } from '../features/reader/ReaderProvider'
import { shelves } from '../features/reader/reader'
import { Analytics } from '../features/analytics/Analytics'

export function LibraryPage() {
  const { libraryPending, libraryFailed } = useReader()
  const { user } = useSession()
  if (libraryPending)
    return (
      <p role="status" className="wrap page">
        Loading your library…
      </p>
    )
  if (libraryFailed)
    return (
      <p role="alert" className="wrap page">
        Unable to load your library.{' '}
        <button className="text-link" onClick={() => window.location.reload()}>
          Retry
        </button>
      </p>
    )
  return (
    <div className="wrap page">
      <Heading
        title="My library"
        description={
          user
            ? 'Your shelves are saved to your account.'
            : 'Guest shelves are saved in this browser.'
        }
      >
        <Link className="btn secondary" to="/dashboard">
          <ChartNoAxesColumn size={18} /> Reading dashboard
        </Link>
      </Heading>
      <Catalog library>
        {(books) => <LibraryBoard key={user?.id ?? 'guest'} books={books} />}
      </Catalog>
    </div>
  )
}

export function DashboardPage() {
  const { reader, libraryPending, libraryFailed } = useReader()
  const { user } = useSession()
  if (libraryPending)
    return (
      <p role="status" className="wrap page">
        Loading your library…
      </p>
    )
  if (libraryFailed)
    return (
      <p role="alert" className="wrap page">
        Unable to load your library.{' '}
        <button className="text-link" onClick={() => window.location.reload()}>
          Retry
        </button>
      </p>
    )
  return (
    <div className="wrap page">
      <Heading
        title="Reading dashboard"
        description={
          user ? 'Your account’s reading progress.' : 'A snapshot of your reading on this device.'
        }
      >
        <Link className="btn secondary" to="/library">
          My library <ArrowRight size={17} />
        </Link>
      </Heading>
      {user && <Analytics owner={user.id} />}
      <Catalog library>
        {(books) => {
          const onShelf = (s: string) => books.filter((b) => reader.books[bookKey(b)]?.shelf === s)
          const reading = onShelf('Reading')
          return (
            <>
              <div className="stats">
                {shelves.map((s) => (
                  <Link key={s} to={'/library?shelf=' + encodeURIComponent(s)}>
                    <span>{labels[s]}</span>
                    <strong>{onShelf(s).length}</strong>
                    <ArrowRight size={18} />
                  </Link>
                ))}
              </div>
              {reading.length ? (
                <section className="section">
                  <h2>In progress</h2>
                  <p>Use the bookmark to update your progress.</p>
                  <BookGrid books={reading.slice(0, 12)} progress />
                  {reading.length > 12 && (
                    <Link className="text-link" to="/library?shelf=Reading">
                      View all {reading.length} in progress
                    </Link>
                  )}
                </section>
              ) : (
                <Empty icon={BookOpen} title="What are you reading?">
                  <p>Move a book to Currently Reading to track your progress here.</p>
                  <Link
                    className="btn"
                    to={Object.keys(reader.books).length ? '/library' : '/explore'}
                  >
                    Choose a book
                  </Link>
                </Empty>
              )}
            </>
          )
        }}
      </Catalog>
    </div>
  )
}
