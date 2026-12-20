import { ArrowRight, Search } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useDiscovery, type Page, searchParams } from './discovery'

export function SearchBox({
  params = new URLSearchParams(),
  local = false,
}: {
  params?: URLSearchParams
  local?: boolean
}) {
  const navigate = useNavigate()
  const query = params.get('q') ?? ''
  const [input, setInput] = useState(query)
  const [debounced, setDebounced] = useState('')
  const [active, setActive] = useState(false)
  const term = input.trim()
  const field = params.get('field') || 'all'
  useEffect(() => {
    if (
      local ||
      !active ||
      field === 'isbn' ||
      /^[0-9 -]+$/.test(term) ||
      term.length < 3 ||
      term === query
    )
      return
    const timeout = window.setTimeout(() => setDebounced(term), 400)
    return () => window.clearTimeout(timeout)
  }, [term, active, query, field, local])
  const suggest =
    !local &&
    active &&
    term.length >= 3 &&
    term === debounced &&
    field !== 'isbn' &&
    term !== query &&
    !/^[0-9 -]+$/.test(term)
  const next = searchParams(params)
  next.delete('page')
  if (term) next.set('q', term)
  else next.delete('q')
  const lookup = new URLSearchParams(next)
  lookup.delete('sort')
  const results = useDiscovery<Page>('suggestions?' + lookup.toString(), suggest)
  return (
    <div
      className="lookup"
      onBlur={(e) => {
        if (!e.currentTarget.contains(e.relatedTarget)) setActive(false)
      }}
      onKeyDown={(e) => {
        if (e.key === 'Escape') setActive(false)
      }}
    >
      <form
        className="search-box"
        role="search"
        onSubmit={(e) => {
          e.preventDefault()
          setActive(false)
          if (!term && !next.has('genre') && !next.has('year') && !next.has('language'))
            next.delete('sort')
          navigate((local ? '/collection?' : '/explore?') + next.toString())
        }}
      >
        <Search size={21} />
        <input
          type="search"
          name="q"
          value={input}
          onChange={(e) => {
            setInput(e.target.value)
            setActive(true)
          }}
          onFocus={() => setActive(true)}
          maxLength={120}
          aria-label="Search books, authors or genres"
          placeholder={
            field === 'all'
              ? 'Search books, authors or ISBN…'
              : 'Search by ' + (field === 'isbn' ? 'ISBN' : field) + '…'
          }
        />
        <button className="icon" type="submit" aria-label="Search">
          <ArrowRight size={21} />
        </button>
      </form>
      {suggest && (
        <div className="lookup-menu" aria-label="Open Library suggestions">
          <small role="status">
            {results.isPending
              ? 'Finding suggestions…'
              : results.isError
                ? 'Suggestions unavailable. Submit to search.'
                : !results.data.data.books.length
                  ? 'No suggestions'
                  : 'Open Library suggestions' + (results.data.cached ? ' · Cached' : '')}
          </small>
          {results.data?.data.books.map((book) => (
            <Link
              key={book.id}
              to={'/books/openlibrary/' + book.id}
              onClick={() => setActive(false)}
            >
              <strong>{book.title}</strong>
              <span>{book.authors.join(', ') || 'Unknown author'}</span>
            </Link>
          ))}
        </div>
      )}
    </div>
  )
}
