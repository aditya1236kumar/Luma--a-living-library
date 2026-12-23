import { Link, useSearchParams } from 'react-router-dom'
import { ArrowLeft, SearchX } from 'lucide-react'
import { Empty, Heading, Select } from '../components/Primitives'
import { Catalog, BookGrid, initialCoverCount } from '../features/catalog/Books'
import { SearchBox } from '../features/catalog/SearchBox'
import { findBooks } from '../features/catalog/catalog'

export function CuratedPage() {
  const [params, setParams] = useSearchParams()
  const q = params.get('q') ?? '',
    genre = params.get('genre') ?? '',
    sort = params.get('sort') ?? ''
  function filter(key: string, value: string) {
    const next = new URLSearchParams(params)
    if (value) next.set(key, value)
    else next.delete(key)
    setParams(next)
  }
  return (
    <div className="wrap page">
      <Link className="text-link" to="/explore">
        <ArrowLeft size={16} /> Search Open Library
      </Link>
      <Heading title="Luma’s collection" description="Search only the books selected by Luma.">
        <SearchBox local key={q} params={params} />
      </Heading>
      <Catalog>
        {(books) => {
          const matches = findBooks(books, q, genre, sort)
          return (
            <>
              <div className="bar row discovery-filters">
                <Select
                  label="Filter by genre"
                  value={genre}
                  onChange={(e) => filter('genre', e.target.value)}
                >
                  <option value="">All genres</option>
                  {[...new Set(books.map((b) => b.genre))].sort().map((g) => (
                    <option key={g}>{g}</option>
                  ))}
                </Select>
                <Select
                  label="Sort curated books"
                  value={sort}
                  onChange={(e) => filter('sort', e.target.value)}
                >
                  <option value="">Curated order</option>
                  <option value="title">Title A–Z</option>
                  <option value="newest">Newest first</option>
                </Select>
                <span role="status">
                  {matches.length} of {books.length} curated books
                </span>
              </div>
              {matches.length ? (
                <section>
                  <h2 className="sr-only">Curated books</h2>
                  <BookGrid books={matches} eagerCount={initialCoverCount()} />
                </section>
              ) : (
                <Empty icon={SearchX} title="No matches in this collection">
                  <Link className="btn" to={'/explore?q=' + encodeURIComponent(q)}>
                    Search Open Library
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
