import { readFileSync } from 'node:fs'
import { it, expect } from 'vitest'
import type { Book } from '../catalog/catalog'
import type { Entry } from '../reader/reader'
import { aliases, profile, recommend, sections, diversify, type Preferences } from './rank'

const books: Book[] = JSON.parse(readFileSync('public/catalog.json', 'utf8'))
const byTitle = (title: string) => books.find((b) => b.title === title)!
const prefs: Preferences = { history: true, genres: [], authors: [], dismissed: [] }
const finished: Entry = { shelf: 'Finished', progress: 100 }
const dune = byTitle('Dune'),
  norwegian = byTitle('Norwegian Wood')
const [home, because, authors, explore, similar] = sections

it('marks cold starts as curated, diversifies genres and never fills a personal section with guesses', () => {
  const p = profile({}, books, prefs)
  const picks = recommend(p, books, home)
  expect(picks.every((x) => x.reason.includes('curated'))).toBe(true)
  expect(new Set(picks.slice(0, 5).map((x) => x.book.genre)).size).toBe(5)
  expect(recommend(p, books, because)).toEqual([])
  expect(recommend(p, books, authors)).toEqual([])
})
it('honors exact preferences, avoids negative evidence and gives truthful explanations', () => {
  const p = profile(
    { [norwegian.isbn]: { ...finished, rating: 5 }, [dune.isbn]: { ...finished, rating: 1 } },
    books,
    prefs,
  )
  expect(recommend(p, books, authors)[0].reason).toContain('You rated Norwegian Wood 5/5')
  expect(recommend(p, books, because)[0].reason).toContain('You completed Norwegian Wood')
  expect(recommend(p, books, home).some((x) => x.book.genre === dune.genre)).toBe(false)
  expect(recommend(p, books, explore).some((x) => x.book.genre === norwegian.genre)).toBe(false)
  expect(
    recommend(profile({}, books, { ...prefs, authors: ['Frank Herbert'] }), books, authors)[0].book,
  ).toEqual(dune)
  expect(
    recommend(profile({}, books, { ...prefs, genres: ['fiction'] }), books, home).every(
      (x) => x.book.genre === 'Fiction',
    ),
  ).toBe(true)
})
it('excludes saved, alternate editions, dismissals and repeated work IDs even with history disabled', () => {
  const copy = { ...norwegian, workId: 'OL1W', isbn: '', title: 'Norwegian WOOD!' }
  const p = profile({ [norwegian.isbn]: { ...finished, rating: 5 } }, books, {
    ...prefs,
    history: false,
    dismissed: aliases(dune),
  })
  expect(p.cold).toBe(true)
  expect(
    recommend(p, [copy, ...books, dune], home).every(
      (x) =>
        ![norwegian.author + '|' + norwegian.title, 'Frank Herbert|Dune'].includes(
          x.book.author + '|' + x.book.title,
        ),
    ),
  ).toBe(true)
  expect(recommend(p, [copy], similar, norwegian)).toHaveLength(0)
  const live = { ...dune, workId: 'OL2W', isbn: '' }
  expect(
    recommend(
      profile({}, books, { ...prefs, genres: ['Science fiction'] }),
      [live, live, dune],
      home,
    ),
  ).toHaveLength(1)
  expect(recommend(p, books, because)).toHaveLength(0)
})
it('uses subjects and summary overlap without mistaking missing authors for matches', () => {
  const p = profile({}, books, prefs)
  const unknown = {
    ...dune,
    genre: '',
    author: 'Unknown author',
    summary: '',
    subjects: ['Ecology'],
  }
  const candidate = { ...unknown, isbn: '', workId: 'OL4W', subjects: ['ecology'] }
  expect(recommend(p, [candidate], similar, unknown)[0].reason).toContain('ecology')
  expect(recommend(p, [{ ...candidate, subjects: [] }], similar, unknown)).toHaveLength(0)
  expect(
    recommend(p, [byTitle('The Left Hand of Darkness')], similar, { ...dune, genre: '' })[0].reason,
  ).toContain('planet')
})
it('matches credited coauthors and imported subjects and blocks all aliases of a dismissal', () => {
  const external = {
    workId: 'OL992W',
    title: 'Study fixture',
    author: 'One, Two',
    authors: ['One', 'Two'],
    genre: '',
    summary: '',
    subjects: ['Botany'],
    isbn: '',
    year: null,
  }
  const p = profile({}, books, { ...prefs, authors: ['Two'], genres: ['Botany'] })
  expect(recommend(p, [external], home)[0]).toMatchObject({
    score: 20,
    reason: 'You chose Two as a preferred author.',
  })
  const hidden = profile({}, books, { ...p.prefs, dismissed: aliases(external) })
  expect(recommend(hidden, [{ ...external, workId: 'OL993W' }], home)).toEqual([])
  const disliked = profile({ [dune.isbn]: { ...finished, rating: 1 } }, books, prefs)
  expect(recommend(disliked, [byTitle('Klara and the Sun')], explore)).toHaveLength(0)
})
it('discounts repeated authors without eliminating a unique strong match', () => {
  const picks = [norwegian, byTitle('The Wind-Up Bird Chronicle'), dune].map((book, i) => ({
    book,
    score: 6 - i,
    reason: '',
  }))
  expect(diversify(picks).map((x) => x.book.title)).toEqual([
    norwegian.title,
    dune.title,
    picks[1].book.title,
  ])
})
it('attributes active progress without calling it a completion and handles history aliases once', () => {
  const snapshot = { ...dune, workId: 'OL3W' }
  const active: Entry = { shelf: 'Reading', progress: 15, snapshot }
  const p = profile({ OL3W: active, [dune.isbn]: { ...active, snapshot: undefined } }, books, prefs)
  expect(p.signals).toHaveLength(1)
  expect(recommend(p, books, because)).toHaveLength(0)
  expect(recommend(p, books, home)[0].reason).toContain('logged progress')
})
