import { useState, type FormEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Compass, SlidersHorizontal, X } from 'lucide-react'
import { Button, Dialog, Empty, Heading, Select } from '../components/Primitives'
import { useSession } from '../features/auth/SessionProvider'
import { api, messageFor } from '../features/auth/client'
import { BookCard, Catalog } from '../features/catalog/Books'
import { bookKey, type Book } from '../features/catalog/catalog'
import { asBook, useDiscovery, type Page } from '../features/catalog/discovery'
import { useReader } from '../features/reader/ReaderProvider'
import {
  aliases,
  profile,
  recommend,
  sections,
  type Section,
  type Preferences,
} from '../features/recommendations/rank'

const path = '/me/recommendations'
const hints: Record<Section, string> = {
  'Recommended for You': 'Choose a genre or author, or include Open Library to find more matches.',
  'Because You Read':
    'Enable reading history and complete a book to find related titles. Low ratings reduce matches.',
  'More From Your Favorite Authors':
    'Choose an author, favorite a book or give it four or five stars. Include Open Library for more works.',
  'Explore Something Different': 'No new subjects to show in this selection.',
  'Similar Books': 'Choose another book or include Open Library to find related titles.',
}

export function RecommendationsPage() {
  const { user } = useSession()
  const { libraryFailed, libraryPending } = useReader()
  const settings = useQuery({
    queryKey: ['private', user?.id, 'recommendations'],
    enabled: !!user,
    gcTime: 0,
    retry: false,
    queryFn: ({ signal }) => api<Preferences>(path, 'GET', undefined, signal),
  })
  if (libraryFailed || settings.isError)
    return (
      <Empty icon={Compass} title="Your recommendations couldn’t load">
        <Button onClick={() => window.location.reload()}>Retry</Button>
      </Empty>
    )
  if (libraryPending || !settings.data)
    return (
      <p className="wrap page" role="status">
        Checking your library…
      </p>
    )
  const prefs = settings.data
  return (
    <div className="wrap page picks">
      <Catalog>
        {(books) => (
          <Recommendations
            curated={books}
            prefs={prefs}
            refresh={async () => {
              await settings.refetch()
            }}
          />
        )}
      </Catalog>
    </div>
  )
}

function Recommendations({
  curated,
  prefs,
  refresh,
}: {
  curated: Book[]
  prefs: Preferences
  refresh: () => Promise<void>
}) {
  const { reader } = useReader()
  const [section, setSection] = useState<Section>(sections[0])
  const [dialog, setDialog] = useState<'edit' | 'reset'>()
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [selected, setSelected] = useState('')
  const [lookup, setLookup] = useState('')
  const p = profile(reader.books, curated, prefs)
  const anchors = [
    ...new Map([...curated, ...p.signals.map((s) => s.book)].map((b) => [bookKey(b), b])).values(),
  ]
  const seed =
    section === 'Similar Books'
      ? (anchors.find((b) => bookKey(b) === selected) ?? anchors[0])
      : undefined
  const lookups = Array.from(
    new Set([
      ...(seed
        ? [seed.genre, ...(seed.subjects ?? [])].filter(Boolean).map((g) => 'subject:' + g)
        : []),
      ...(seed && seed.author !== 'Unknown author'
        ? ['author:' + (seed.authors?.[0] || seed.author)]
        : []),
      ...p.authors.map((a) => 'author:' + a),
      ...p.genres.map((g) => 'subject:' + g),
      ...p.interests.map((a) => 'author:' + a),
    ]),
  ).filter((x) => x.length <= 127)
  const term = lookups.includes(lookup) ? lookup : ''
  const remote = useDiscovery<Page>(
    'books?limit=24&field=' +
      term.split(':')[0] +
      '&q=' +
      encodeURIComponent(term.slice(term.indexOf(':') + 1)),
    !!term,
  )
  const extra = term && remote.isSuccess ? remote.data.data.books.map((b) => asBook(b)) : []
  const picks = recommend(p, [...curated, ...extra], section, seed)
  const cold = p.cold && section === sections[0]

  async function write(method: string, body?: unknown) {
    setPending(true)
    setError('')
    setMessage('')
    try {
      await api(path + (method === 'POST' ? '/dismiss' : ''), method, body)
      await refresh()
      if (method !== 'POST') {
        setLookup('')
        setSelected('')
        setSection(sections[0])
      }
      setDialog(undefined)
      setMessage(
        method === 'DELETE'
          ? 'Personalization reset. History is off.'
          : method === 'POST'
            ? 'Recommendation dismissed.'
            : 'Preferences saved.',
      )
    } catch (e) {
      setError(messageFor(e))
    } finally {
      setPending(false)
    }
  }
  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    function values(name: string) {
      return [
        ...new Set(
          String(form.get(name) ?? '')
            .split(',')
            .map((s) => s.trim())
            .filter(Boolean),
        ),
      ]
    }
    const genres = values('genres'),
      authors = values('authors')
    if ([genres, authors].some((list) => list.length > 12 || list.some((s) => s.length > 100))) {
      setError('Use up to 12 entries per field, each no longer than 100 characters.')
      return
    }
    void write('PUT', { authors, genres, history: form.has('history') })
  }
  function close() {
    if (!pending) {
      setDialog(undefined)
      setError('')
    }
  }
  return (
    <>
      <Heading title="Recommendations" description="Find your next read and see why it fits.">
        <Button
          onClick={() => {
            setError('')
            setDialog('edit')
          }}
          disabled={pending}
        >
          <SlidersHorizontal size={16} />
          Reading preferences
        </Button>
      </Heading>
      <nav className="choice-tabs" aria-label="Recommendation sections">
        {sections.map((s) => (
          <button
            key={s}
            aria-pressed={s === section}
            onClick={() => {
              setSection(s)
              setMessage('')
            }}
          >
            {s}
          </button>
        ))}
      </nav>
      <section className="picks-intro">
        <div>
          <p className="eyebrow">
            {prefs.history ? 'Reading history on' : 'Reading history off'} · Saved books excluded
          </p>
          <h2>{cold ? 'A place to start' : section}</h2>
          <p>
            {cold
              ? 'Curated by Luma. Choose a genre or author to personalize this shelf.'
              : section === 'Similar Books'
                ? 'Compare subjects, authors and description wording.'
                : section === 'Explore Something Different'
                  ? 'Discover subjects outside your current profile.'
                  : 'Your preferences and library stay private. Each pick lists a reason.'}
          </p>
        </div>
        <div className="picks-options">
          {seed && (
            <div>
              Find titles similar to
              <Select
                label="Reference book"
                value={bookKey(seed)}
                onChange={(e) => {
                  setSelected(e.target.value)
                  setLookup('')
                }}
              >
                {anchors.map((b) => (
                  <option key={bookKey(b)} value={bookKey(b)}>
                    {b.title}
                  </option>
                ))}
              </Select>
            </div>
          )}
          {lookups.length > 0 && (
            <div>
              <Select
                label="Expand with Open Library"
                value={term}
                onChange={(e) => setLookup(e.target.value)}
              >
                <option value="">Luma’s collection only</option>
                {lookups.map((l) => (
                  <option key={l} value={l}>
                    Include {l.slice(l.indexOf(':') + 1)} · {l.split(':')[0]}
                  </option>
                ))}
              </Select>
              <small>Choosing an author or subject sends that search to Open Library.</small>
            </div>
          )}
        </div>
      </section>
      {term && (
        <p role="status">
          {remote.isError
            ? 'Open Library unavailable. Showing only Luma’s collection.'
            : remote.isPending
              ? 'Searching Open Library…'
              : remote.data.data.returned +
                ' Open Library candidates before filtering' +
                (remote.data.cached ? ' · Cached' : '')}
        </p>
      )}
      <div role="status">{message}</div>
      {!dialog && error && <p role="alert">{error}</p>}
      {picks.length ? (
        <div className="pick-grid">
          {picks.map(({ book, reason }) => (
            <div key={bookKey(book)} className="pick">
              <BookCard book={book} />
              <p>{reason}</p>
              <button
                className="text-link"
                disabled={pending}
                aria-label={'Dismiss ' + book.title}
                onClick={() => void write('POST', { keys: aliases(book) })}
              >
                <X size={15} />
                Dismiss
              </button>
            </div>
          ))}
        </div>
      ) : (
        !remote.isFetching && (
          <Empty icon={Compass} title="No eligible matches">
            <p>{hints[section]}</p>
          </Empty>
        )
      )}
      <Button
        className="secondary"
        disabled={pending}
        onClick={() => {
          setError('')
          setDialog('reset')
        }}
      >
        Reset personalization
      </Button>
      {dialog === 'edit' && (
        <Dialog title="Reading preferences" onClose={close}>
          <form className="pick-form" onSubmit={submit}>
            <p>Separate entries with commas. Choose up to 12 per field.</p>
            <label>
              Favorite genres or subjects
              <input
                name="genres"
                defaultValue={prefs.genres.join(', ')}
                placeholder="Science fiction, Memoir"
              />
            </label>
            <label>
              Preferred authors
              <input
                name="authors"
                defaultValue={prefs.authors.join(', ')}
                placeholder="Ursula K. Le Guin"
              />
            </label>
            <label className="row">
              <input type="checkbox" name="history" defaultChecked={prefs.history} />
              Use my ratings, favorites and reading progress
            </label>
            <small>
              We match whole names and subjects. Available genres include{' '}
              {[...new Set(curated.map((b) => b.genre))].join(', ')}.
            </small>
            {error && <p role="alert">{error}</p>}
            <Button type="submit" disabled={pending}>
              Save preferences
            </Button>
          </form>
        </Dialog>
      )}
      {dialog === 'reset' && (
        <Dialog title="Reset personalization?" onClose={close}>
          <p>
            This clears chosen authors, genres and dismissals and turns off history. Your library,
            ratings and reading records will stay intact.
          </p>
          {error && <p role="alert">{error}</p>}
          <div className="row">
            <Button disabled={pending} onClick={() => void write('DELETE')}>
              Confirm reset
            </Button>
            <Button disabled={pending} className="secondary" onClick={close}>
              Cancel
            </Button>
          </div>
        </Dialog>
      )}
    </>
  )
}
