import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import type { Book } from '../catalog/catalog'
import type { Reader } from '../reader/reader'
import { profile, recommend, sections } from './rank'

// Synthetic reader intents with manually nominated next books. Labels never enter ranking.
const cases = [
  { seed: 'Dune', target: ['The Left Hand of Darkness', 'Klara and the Sun'] },
  { seed: 'Norwegian Wood', target: ['The Wind-Up Bird Chronicle'] },
  { seed: 'Educated', target: ['When Breath Becomes Air'] },
  { seed: 'The Midnight Library', target: ['The Night Circus'] },
  { seed: 'Frankenstein', target: ['The Left Hand of Darkness', 'Klara and the Sun'] },
  { genre: 'Classics', target: ['East of Eden', 'Siddhartha', 'Frankenstein'] },
  { author: 'Toni Morrison', target: ['The Bluest Eye'] },
  { seed: 'The Creative Act', target: ['The Anthropocene Reviewed', 'Meditations'] },
]
const books: Book[] = JSON.parse(readFileSync('public/catalog.json', 'utf8'))
function metrics(top: Book[], gold: string[]) {
  const gain = (i: number) => 1 / Math.log2(i + 2)
  const hits = top.slice(0, 3).map((b, i) => (gold.includes(b.title) ? gain(i) : 0))
  const count = hits.filter(Boolean).length
  return [
    count / 3,
    count / gold.length,
    hits.reduce((a, b) => a + b, 0) / gold.slice(0, 3).reduce((a, _, i) => a + gain(i), 0),
  ]
}
it('measures macro precision, recall and normalized discounted cumulative gain at three', () => {
  const ranked: number[][] = [],
    genreOnly: number[][] = [],
    baseline: number[][] = []
  const covered = new Set<string>()
  for (const c of cases) {
    const history: Reader['books'] = {}
    const seed = books.find((b) => b.title === c.seed)
    if (c.seed) expect(seed).toBeDefined()
    if (seed) history[seed.isbn] = { shelf: 'Finished', progress: 100, rating: 5 }
    expect(books.filter((b) => c.target.includes(b.title))).toHaveLength(c.target.length)
    const p = profile(history, books, {
      history: true,
      genres: c.genre ? [c.genre] : [],
      authors: c.author ? [c.author] : [],
      dismissed: [],
    })
    const top = recommend(p, books, sections[0])
      .slice(0, 3)
      .map((x) => x.book)
    expect(top).not.toContain(seed)
    top.forEach((b) => covered.add(b.isbn))
    ranked.push(metrics(top, c.target))
    const genre = c.genre ?? seed?.genre
    const eligible = books.filter((b) => b !== seed)
    genreOnly.push(
      metrics(
        eligible.filter((b) => !genre || b.genre === genre),
        c.target,
      ),
    )
    baseline.push(
      metrics(
        books.filter((b) => b !== seed),
        c.target,
      ),
    )
    console.log(
      c.seed ?? c.genre ?? c.author,
      top.map((b) => b.title),
    )
  }
  const mean = (rows: number[][]) =>
    rows[0].map((_, i) => rows.reduce((sum, row) => sum + row[i], 0) / rows.length)
  console.log('At 3', {
    ranked: mean(ranked),
    genreOnly: mean(genreOnly),
    baseline: mean(baseline),
    coverage: covered.size / books.length,
  })
  expect(mean(ranked)[2]).toBeGreaterThan(mean(baseline)[2])
})
