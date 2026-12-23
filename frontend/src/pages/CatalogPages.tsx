import { Link, useSearchParams, useParams } from 'react-router-dom'
import { ArrowLeft, ArrowRight, ArrowUpRight, BookOpen, SearchX } from 'lucide-react'
import { Heading, Empty, Select } from '../components/Primitives'
import {
  BookGrid,
  Catalog,
  Shelf,
  Cover,
  SaveBook,
  initialCoverCount,
} from '../features/catalog/Books'
import { SearchBox } from '../features/catalog/SearchBox'
import {
  asBook,
  useDiscovery,
  searchParams,
  type Page,
  countLabel,
  isbn as isbnPattern,
} from '../features/catalog/discovery'
import { Loading, Source, Unavailable, languages } from './WorkPage'
import { useReader } from '../features/reader/ReaderProvider'

function DiscoverResults({ params }: { params: URLSearchParams }) {
  const result = useDiscovery<Page>('books?' + params.toString())
  const href = (number: number) => {
    const next = new URLSearchParams(params)
    if (number === 1) next.delete('page')
    else next.set('page', String(number))
    return '/explore?' + next.toString()
  }
  if (result.isPending) return <Loading />
  if (result.isError) return <Unavailable error={result.error} retry={result.refetch} />
  const page = result.data.data
  const q = params.get('q') || ''
  const number = q.replace(/[ -]/g, '').toUpperCase()
  const selected =
    ['all', 'isbn'].includes(params.get('field') || 'all') && isbnPattern.test(number)
      ? number
      : undefined
  const pageNav = (
    <nav aria-label="Search pages" className="pagination row">
      {page.page > 1 && (
        <Link className="btn secondary" to={href(page.page - 1)}>
          <ArrowLeft size={16} /> Previous
        </Link>
      )}
      <span aria-current="page">Page {page.page}</span>
      {page.hasNext && (
        <Link className="btn secondary" to={href(page.page + 1)}>
          Next <ArrowRight size={16} />
        </Link>
      )}
    </nav>
  )
  return (
    <>
      <div className="discovery-meta row spread" role="status">
        <span>
          {countLabel(page)} {q && <>for “{q}”</>}
        </span>
        <Source cached={result.data.cached} />
      </div>
      {page.books.length ? (
        <section>
          <h2 className="sr-only">Search results</h2>
          <BookGrid
            books={page.books.map((book) => asBook(book, selected))}
            eagerCount={initialCoverCount()}
          />
        </section>
      ) : (
        <Empty icon={SearchX} title={page.page > 1 ? 'No books on this page' : 'No matching books'}>
          <p>
            {page.page > 1
              ? 'Go back to the first page of these results.'
              : 'Try fewer filters, a different title or another spelling.'}
          </p>
          <Link className="btn" to={page.page > 1 ? href(1) : '/explore'}>
            {page.page > 1 ? 'First page' : 'Clear search and filters'}
          </Link>
        </Empty>
      )}
      {(page.page > 1 || page.hasNext) && pageNav}
    </>
  )
}

export function ExplorePage() {
  const [raw, setParams] = useSearchParams()
  const params = searchParams(raw)
  const active = ['q', 'genre', 'year', 'language'].some((k) => params.has(k))
  function filter(name: string, value: string) {
    const next = new URLSearchParams(params)
    next.delete('page')
    if (value) next.set(name, value)
    else next.delete(name)
    setParams(next)
  }
  return (
    <div className="wrap page">
      <Heading
        title="Explore books"
        description="Search Open Library or browse Luma’s featured collections."
      >
        <SearchBox key={params.get('q') ?? ''} params={params} />
      </Heading>
      <div className="bar row discovery-filters">
        <Select
          label="Search by"
          value={params.get('field') ?? ''}
          onChange={(e) => filter('field', e.target.value)}
        >
          <option value="">All fields</option>
          <option value="title">Title</option>
          <option value="author">Author</option>
          <option value="isbn">ISBN</option>
          <option value="subject">Subject</option>
        </Select>
        <Select
          label="Filter by genre"
          value={params.get('genre') ?? ''}
          onChange={(e) => filter('genre', e.target.value)}
        >
          <option value="">All genres</option>
          {Array.from(
            new Set([
              'Classics',
              'Fantasy',
              'Fiction',
              'History',
              'Memoir',
              'Mystery',
              'Nonfiction',
              'Philosophy',
              'Poetry',
              'Romance',
              'Science',
              'Science fiction',
              'Biography',
              'Psychology',
              'Art',
              params.get('genre'),
            ]),
          )
            .filter(Boolean)
            .map((g) => (
              <option key={g}>{g}</option>
            ))}
        </Select>
        <Select
          label="Filter by language"
          value={params.get('language') ?? ''}
          onChange={(e) => filter('language', e.target.value)}
        >
          <option value="">All languages</option>
          {Object.entries(languages).map(([code, name]) => (
            <option key={code} value={code}>
              {name}
            </option>
          ))}
        </Select>
        <form
          className="year-filter row"
          key={params.get('year') ?? ''}
          onSubmit={(e) => {
            e.preventDefault()
            filter('year', String(new FormData(e.currentTarget).get('year') ?? ''))
          }}
        >
          <input
            type="number"
            name="year"
            aria-label="First publication year"
            placeholder="Year"
            title="First publication year"
            min={1}
            max={9999}
            defaultValue={params.get('year') ?? ''}
          />
          <button type="submit" className="icon" aria-label="Apply publication year">
            <ArrowRight size={16} />
          </button>
        </form>
        {active && (
          <Select
            label="Sort books"
            value={params.get('sort') ?? ''}
            onChange={(e) => filter('sort', e.target.value)}
          >
            <option value="">Relevance</option>
            <option value="newest">Newest first</option>
            <option value="oldest">Oldest first</option>
          </Select>
        )}
        <Link className="text-link" to="/recommendations">
          Recommended for You
        </Link>
        {!params.size && (
          <Link className="text-link" to="/collection">
            Curated collection
          </Link>
        )}
        {!!params.size && (
          <Link className="text-link" to="/explore">
            Clear all
          </Link>
        )}
      </div>
      {active ? (
        <DiscoverResults params={params} />
      ) : (
        <Catalog>
          {(books) => (
            <>
              <p className="eyebrow">Curated by Luma · Featured collections</p>
              <Shelf
                title="Modern voices"
                books={books.filter((b) => b.year && b.year >= 2000)}
                eagerCount={initialCoverCount()}
              />
              <Shelf
                title="Across the decades"
                books={books.filter((b) => !b.year || b.year < 2000)}
              />
            </>
          )}
        </Catalog>
      )}
    </div>
  )
}

export function BookPage() {
  const { isbn } = useParams()
  const { reader } = useReader()
  return (
    <div className="wrap page">
      <Link to="/explore" className="text-link">
        <ArrowLeft size={17} />
        Explore books
      </Link>
      <Catalog>
        {(books) => {
          const book = books.find((b) => b.isbn === isbn)
          if (!book)
            return (
              <Empty icon={BookOpen} title="Book not found">
                <Link className="btn" to="/explore">
                  Browse the collection
                </Link>
              </Empty>
            )
          const entry = reader.books[book.isbn]
          const related = books.filter(
            (b) => b.isbn !== book.isbn && (b.genre === book.genre || b.author === book.author),
          )
          return (
            <>
              <article className="details">
                <Cover book={book} />
                <div>
                  <Link className="eyebrow" to={'/explore?genre=' + encodeURIComponent(book.genre)}>
                    {book.genre}
                  </Link>
                  <h1>{book.title}</h1>
                  <Link className="byline" to={'/explore?q=' + encodeURIComponent(book.author)}>
                    {book.author}
                  </Link>
                  <p className="summary">{book.summary}</p>
                  <Link className="text-link" to={'/explore?field=isbn&q=' + book.isbn}>
                    Find this edition in Open Library <ArrowRight size={16} />
                  </Link>
                  <div className="row actions">
                    <SaveBook book={book} />
                    <a
                      className="text-link"
                      href={'https://openlibrary.org/isbn/' + book.isbn}
                      target="_blank"
                      rel="noopener noreferrer"
                    >
                      Open Library <ArrowUpRight size={16} />
                    </a>
                  </div>
                  {entry && (
                    <p className="shelf-note">
                      {entry.shelf} · {entry.progress}% complete
                    </p>
                  )}
                  <dl className="facts">
                    {book.year && (
                      <div>
                        <dt>First published</dt>
                        <dd>{book.year}</dd>
                      </div>
                    )}
                    <div>
                      <dt>Edition ISBN</dt>
                      <dd>{book.isbn}</dd>
                    </div>
                  </dl>
                </div>
              </article>
              {!!related.length && (
                <section className="section">
                  <h2>Related picks from Luma’s collection</h2>
                  <BookGrid books={related} />
                </section>
              )}
            </>
          )
        }}
      </Catalog>
    </div>
  )
}
