import { useState } from 'react'
import { preload } from 'react-dom'
import { useReader } from '../features/reader/ReaderProvider'
import day from '../assets/reading-valley.webp'
import night from '../assets/moonlit-valley.webp'
import { Link } from 'react-router-dom'
import { ArrowUpRight } from 'lucide-react'
import { Catalog, curatedCover, initialCoverCount, Shelf } from '../features/catalog/Books'
import { SearchBox } from '../features/catalog/SearchBox'

declare const __HOME_ISBNS__: string[]

export function HomePage() {
  const { reader } = useReader()
  const [eagerCount] = useState(initialCoverCount)
  preload(reader.theme === 'dark' ? night : day, { as: 'image', fetchPriority: 'high' })
  for (const isbn of __HOME_ISBNS__.slice(0, eagerCount)) {
    preload(curatedCover(isbn), { as: 'image', referrerPolicy: 'no-referrer' })
  }
  return (
    <>
      <section className="hero">
        <div className="wrap">
          <div className="hero-copy">
            <h1>
              A Living <em>Library</em>
              <span>.</span>
            </h1>
            <p>
              Discover remarkable books, build your personal library, and follow your curiosity.
            </p>
            <SearchBox />
            <div className="suggestions row">
              <span>Explore</span>
              {['Fiction', 'Classics', 'Philosophy', 'Memoir'].map((genre) => (
                <Link key={genre} to={'/explore?genre=' + genre}>
                  {genre}
                </Link>
              ))}
            </div>
          </div>
        </div>
      </section>
      <div className="wrap home-content">
        <Catalog>
          {(books) => (
            <>
              <Shelf title="Curated picks" books={books} eagerCount={eagerCount} />
              <section className="genres section">
                <h2>Browse by genre</h2>
                <div>
                  {[...new Set(books.map((b) => b.genre))].sort().map((genre) => (
                    <Link to={'/explore?genre=' + encodeURIComponent(genre)} key={genre}>
                      {genre}
                      <ArrowUpRight size={19} />
                    </Link>
                  ))}
                </div>
              </section>
            </>
          )}
        </Catalog>
      </div>
    </>
  )
}
