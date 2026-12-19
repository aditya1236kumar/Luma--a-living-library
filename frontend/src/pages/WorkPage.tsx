import { Link, useParams, useSearchParams } from 'react-router-dom'
import { ArrowLeft, ArrowUpRight, CloudOff } from 'lucide-react'
import { Button, Empty } from '../components/Primitives'
import { BookGrid, Cover, SaveBook } from '../features/catalog/Books'
import {
  asBook,
  readingUrl,
  searchMessage,
  type Detail,
  type Page,
  useDiscovery,
  workId,
} from '../features/catalog/discovery'
import { useReader } from '../features/reader/ReaderProvider'

export const languages: Record<string, string> = {
  pol: 'Polish',
  dan: 'Danish',
  wel: 'Welsh',
  sco: 'Scots',
  ast: 'Asturian',
  baq: 'Basque',
  heb: 'Hebrew',
  eng: 'English',
  hin: 'Hindi',
  ben: 'Bengali',
  tam: 'Tamil',
  tel: 'Telugu',
  mar: 'Marathi',
  urd: 'Urdu',
  fre: 'French',
  ger: 'German',
  spa: 'Spanish',
  ita: 'Italian',
  por: 'Portuguese',
  chi: 'Chinese',
  jpn: 'Japanese',
  rus: 'Russian',
  ara: 'Arabic',
  dut: 'Dutch',
  kor: 'Korean',
  lat: 'Latin',
}
function names(codes: string[]) {
  return codes.map((code) => languages[code] ?? code.toUpperCase()).join(', ')
}

export function Loading() {
  return (
    <div className="grid-books" role="status">
      <span className="sr-only">Loading Open Library…</span>
      {Array.from({ length: 6 }, (_, i) => (
        <div className="skeleton" key={i} />
      ))}
    </div>
  )
}
export function Source({ cached }: { cached: boolean }) {
  return <span className="source">Open Library · {cached ? 'Cached' : 'Live'}</span>
}
export function Unavailable({ error, retry }: { error: Error; retry: () => unknown }) {
  return (
    <Empty icon={CloudOff} title="Catalog request failed">
      <p role="alert">{searchMessage(error)}</p>
      <Button onClick={() => void retry()}>Try again</Button>
    </Empty>
  )
}

function Related({ details }: { details: Detail }) {
  const subject = details.subjects.find((s) => s.length <= 80)
  const term = subject || details.book.authors[0]
  const params = new URLSearchParams({
    field: subject ? 'subject' : 'author',
    q: term || '',
    limit: '7',
  })
  const result = useDiscovery<Page>('books?' + params.toString(), !!term)
  if (!term) return null
  const matches = result.data?.data.books.filter((b) => b.id !== details.book.id).slice(0, 6)
  return (
    <section className="section">
      <h2>
        {subject ? 'More on ' : 'More by '}
        {term}
      </h2>
      {result.isPending ? (
        <Loading />
      ) : result.isError ? (
        <p>
          Related books could not be loaded.{' '}
          <button className="text-link" onClick={() => void result.refetch()}>
            Retry
          </button>
        </p>
      ) : (
        <>
          <Source cached={result.data.cached} />
          {matches?.length ? (
            <BookGrid books={matches.map((b) => asBook(b))} />
          ) : (
            <p>No other books found.</p>
          )}
        </>
      )}
    </section>
  )
}

export function WorkPage() {
  const { id = '' } = useParams()
  const [params] = useSearchParams()
  const selected = params.get('isbn') ?? ''
  const { reader } = useReader()
  const entry = reader.books[id]
  const result = useDiscovery<Detail>(
    'books/' + encodeURIComponent(id) + (selected ? '?isbn=' + encodeURIComponent(selected) : ''),
    workId.test(id),
  )
  if (!workId.test(id))
    return (
      <div className="wrap page">
        <h1>Invalid book link</h1>
        <Link to="/explore">Explore books</Link>
      </div>
    )
  if (result.isPending)
    return (
      <div className="wrap page">
        <Loading />
      </div>
    )
  if (result.isError) {
    const saved = entry?.snapshot
    return (
      <div className="wrap page">
        <Link className="text-link" to="/explore">
          Explore books
        </Link>
        {saved && (
          <article className="details">
            <Cover book={saved} />
            <div>
              <p className="eyebrow">Saved in your library</p>
              <h1>{saved.title}</h1>
              <p>{saved.author}</p>
              <SaveBook book={saved} />
            </div>
          </article>
        )}
        <Unavailable error={result.error} retry={result.refetch} />
      </div>
    )
  }
  const details = result.data.data
  const work = details.book,
    edition = work.edition
  const book = asBook(work, selected)
  const archive = readingUrl(edition.archiveId)
  const facts = [
    ['First published', work.year],
    ['Editions', work.editionCount],
    ['Selected edition', edition.title],
    ['Published', edition.date],
    ['Publisher', edition.publisher],
    ['Edition ISBN', edition.isbn],
    ['Pages', edition.pages],
    ['Edition language', names(edition.languages)],
    ['Languages across editions', names(work.languages)],
  ]
  return (
    <div className="wrap page">
      <div className="row spread discovery-meta">
        <Link to="/explore" className="text-link">
          <ArrowLeft size={17} /> Explore books
        </Link>
        <Source cached={result.data.cached} />
      </div>
      <article className="details work">
        <Cover book={book} />
        <div>
          <h1>{work.title}</h1>
          <div className="byline">
            {work.authors.length
              ? work.authors.map((author, i) => (
                  <span key={author}>
                    {i > 0 ? ', ' : ''}
                    <Link to={'/explore?field=author&q=' + encodeURIComponent(author)}>
                      {author}
                    </Link>
                  </span>
                ))
              : 'Unknown author'}
          </div>
          <p className="summary">
            {details.description || 'No description is available for this work.'}
          </p>
          {details.partial && (
            <p className="notice" role="status">
              Some metadata could not be loaded.{' '}
              <button className="text-link" onClick={() => void result.refetch()}>
                Retry
              </button>
            </p>
          )}
          <div className="row actions">
            <SaveBook book={book} />
            <a
              className="text-link"
              href={'https://openlibrary.org/works/' + work.id}
              target="_blank"
              rel="noopener noreferrer"
            >
              View work <ArrowUpRight size={16} />
            </a>
            {edition.id && (
              <a
                className="text-link"
                href={'https://openlibrary.org/books/' + edition.id}
                target="_blank"
                rel="noopener noreferrer"
              >
                Check reading options <ArrowUpRight size={16} />
              </a>
            )}
            {archive && (
              <a className="text-link" href={archive} target="_blank" rel="noopener noreferrer">
                Internet Archive <ArrowUpRight size={16} />
              </a>
            )}
          </div>
          {entry && (
            <p className="shelf-note">
              {entry.shelf} · {entry.progress}% complete
            </p>
          )}
          <dl className="facts">
            {facts.map(([label, value]) =>
              value ? (
                <div key={label}>
                  <dt>{label}</dt>
                  <dd>{value}</dd>
                </div>
              ) : null,
            )}
          </dl>
          {!!details.subjects.length && (
            <div className="subjects row">
              {details.subjects.slice(0, 9).map((subject) => (
                <Link
                  key={subject}
                  className="pill"
                  to={'/explore?field=subject&q=' + encodeURIComponent(subject)}
                >
                  {subject}
                </Link>
              ))}
            </div>
          )}
        </div>
      </article>
      <Related details={details} />
    </div>
  )
}
