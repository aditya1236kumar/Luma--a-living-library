import { bookKey, type Book } from '../catalog/catalog'
import type { Reader, Entry } from '../reader/reader'

export type Preferences = {
  history: boolean
  genres: string[]
  authors: string[]
  dismissed: string[]
}
export type Pick = { book: Book; score: number; reason: string }
export const sections = [
  'Recommended for You',
  'Because You Read',
  'More From Your Favorite Authors',
  'Explore Something Different',
  'Similar Books',
] as const
export type Section = (typeof sections)[number]

function normalize(text: string) {
  return text
    .normalize('NFKC')
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim()
}
const credits = (book: Book) =>
  book.authors?.length
    ? book.authors
    : book.author && book.author !== 'Unknown author'
      ? [book.author]
      : []
const topics = (book: Book) => [...new Set([book.genre, ...(book.subjects ?? [])].filter(Boolean))]
const matches = (a: string[], b: string[]) => {
  const keys = new Set(b.map(normalize).filter(Boolean))
  return a.filter((item) => keys.has(normalize(item)))
}

export function aliases(book: Book) {
  const author = normalize(credits(book)[0] ?? '')
  const title = normalize(book.title)
  return [
    book.workId,
    book.isbn,
    author && title ? 'work:' + title.slice(0, 240) + '|' + author.slice(0, 145) : '',
  ].filter((id): id is string => !!id)
}

const common = new Set(
  'their they them with from that this what into through about when these those which there years other some where while young first under after before during'.split(
    ' ',
  ),
)
function features(book: Book) {
  const words = new Set(
    normalize(book.summary)
      .split(' ')
      .filter((w) => w.length >= 4 && !common.has(w)),
  )
  return { book, authors: credits(book), subjects: topics(book), words }
}
type Features = ReturnType<typeof features>

function similarity(a: Features, b: Features) {
  const author = matches(a.authors, b.authors)[0]
  const shared = matches(a.subjects, b.subjects)
  const words = [...a.words].filter((word) => b.words.has(word))
  const overlap = words.length >= 2 ? words.length / Math.sqrt(a.words.size * b.words.size) : 0
  const score = (author ? 4 : 0) + Math.min(3, shared.length) * 2 + 3 * overlap
  const link = author
    ? 'Also by ' + author
    : shared.length
      ? 'Shared subject · ' + shared[0]
      : 'Both descriptions mention “' + words.slice(0, 2).join('” and “') + '”'
  return { score, link }
}

function weight(entry: Entry) {
  const stars = entry.rating ?? 0
  if (stars === 1 || stars === 2) return stars - 3
  if (entry.shelf === 'Dropped' && !entry.favorite && stars < 4) return -1
  return (
    (entry.favorite ? 3 : 0) +
    Math.max(0, stars - 3) +
    (entry.shelf === 'Finished' ? 2 : entry.progress > 0 ? 0.5 : 0)
  )
}

export function profile(books: Reader['books'], curated: Book[], prefs: Preferences) {
  const excluded = new Set(prefs.dismissed)
  const seen = new Set<string>()
  const signals = []
  const collection = new Map(curated.map((b) => [b.isbn, b]))
  for (const [key, entry] of Object.entries(books)) {
    excluded.add(key)
    const snapshot = entry.snapshot
    const local = collection.get(snapshot?.isbn || key)
    const book = local ? { ...local, subjects: snapshot?.subjects } : snapshot
    if (!book) continue
    const ids = [...aliases(book), ...(snapshot ? aliases(snapshot) : [])]
    ids.forEach((id) => excluded.add(id))
    if (!prefs.history || ids.some((id) => seen.has(id))) continue
    ids.forEach((id) => seen.add(id))
    const strength = weight(entry)
    if (strength) signals.push({ ...features(book), strength, entry })
  }
  signals.sort((a, b) => b.strength - a.strength)
  const positive = signals.filter((s) => s.strength > 0)
  const favorites = positive.filter((s) => s.entry.favorite || (s.entry.rating ?? 0) >= 4)
  const authors = [...new Set([...prefs.authors, ...favorites.flatMap((s) => s.authors)])]
  const genres = [...new Set([...prefs.genres, ...positive.flatMap((s) => s.subjects)])]
  const interests = [...prefs.authors, ...positive.flatMap((s) => s.authors)]
  return {
    prefs,
    excluded,
    signals,
    authors,
    genres,
    interests,
    cold: !positive.length && !prefs.genres.length && !prefs.authors.length,
  }
}
export type Profile = ReturnType<typeof profile>

function score(
  candidate: Features,
  p: Profile,
  section: Section,
  seed?: Features,
): Pick | undefined {
  const { book, authors, subjects } = candidate
  const author = matches(authors, p.prefs.authors)[0]
  const genre = matches(subjects, p.prefs.genres)[0]
  if (section === 'Similar Books') {
    if (!seed) return
    const sim = similarity(candidate, seed)
    if (sim.score) return { book, score: sim.score, reason: sim.link + ' · ' + seed.book.title }
    return
  }
  if (section === 'Explore Something Different') {
    if (
      !subjects.length ||
      matches(subjects, p.genres).length ||
      matches(authors, p.interests).length ||
      p.signals.some((s) => s.strength < 0 && similarity(candidate, s).score > 0)
    )
      return
    return {
      book,
      score: 1,
      reason: p.cold
        ? 'Browse a different shelf · ' + subjects[0]
        : 'A subject outside your profile · ' + subjects[0],
    }
  }
  const favoriteOnly = section === 'More From Your Favorite Authors'
  const finishedOnly = section === 'Because You Read'
  let total = 0,
    best = 0,
    reason = ''
  function contribute(points: number, why: string) {
    total += points
    if (points > best) {
      best = points
      reason = why
    }
  }
  if (!finishedOnly) {
    if (author) contribute(12, 'You chose ' + author + ' as a preferred author.')
    if (genre && !favoriteOnly) contribute(8, 'You selected ' + genre + '.')
  }
  for (const signal of p.signals) {
    const { entry, strength } = signal
    const sharedAuthor = matches(authors, signal.authors)[0]
    if (finishedOnly && entry.shelf !== 'Finished') continue
    if (favoriteOnly && (!sharedAuthor || (!entry.favorite && (entry.rating ?? 0) < 4))) continue
    const sim = similarity(candidate, signal)
    if (!sim.score) continue
    const activity = finishedOnly
      ? 'You completed'
      : entry.favorite
        ? 'You favorited'
        : (entry.rating ?? 0) >= 4
          ? 'You rated'
          : entry.shelf === 'Finished'
            ? 'You completed'
            : 'You logged progress on'
    const rating = activity === 'You rated' ? ' ' + entry.rating + '/5' : ''
    contribute(
      strength * sim.score,
      activity + ' ' + signal.book.title + rating + '. ' + sim.link + '.',
    )
  }
  if (total > 0 && reason) return { book, score: total, reason }
  if (section === 'Recommended for You' && p.cold && total === 0 && !book.workId)
    return { book, score: 1, reason: 'From Luma’s curated collection · ' + book.genre }
}

// Greedily discount repeated authors and subjects without inventing new matches.
export function diversify(ranked: Pick[], limit = 12) {
  const rest = [...ranked]
  const result: Pick[] = []
  const authors = new Map<string, number>(),
    genres = new Map<string, number>()
  function keys(book: Book) {
    return [normalize(credits(book)[0] ?? ''), normalize(topics(book)[0] ?? '')]
  }
  while (rest.length && result.length < limit) {
    let index = 0,
      best = -1
    rest.forEach((pick, i) => {
      const [author, genre] = keys(pick.book)
      const adjusted =
        pick.score / (1 + 1.5 * (authors.get(author) ?? 0) + 0.55 * (genres.get(genre) ?? 0))
      if (adjusted > best) {
        best = adjusted
        index = i
      }
    })
    const next = rest.splice(index, 1)[0]
    result.push(next)
    const [author, genre] = keys(next.book)
    if (author) authors.set(author, (authors.get(author) ?? 0) + 1)
    if (genre) genres.set(genre, (genres.get(genre) ?? 0) + 1)
  }
  return result
}

export function recommend(p: Profile, pool: Book[], section: Section, seed?: Book) {
  const blocked = new Set(p.excluded)
  const anchor = seed && features(seed)
  if (seed) aliases(seed).forEach((id) => blocked.add(id))
  const ranked: Pick[] = []
  for (const book of pool) {
    if (!bookKey(book) || aliases(book).some((id) => blocked.has(id))) continue
    const pick = score(features(book), p, section, anchor)
    if (!pick) continue
    aliases(book).forEach((id) => blocked.add(id))
    ranked.push(pick)
  }
  return diversify(ranked)
}
