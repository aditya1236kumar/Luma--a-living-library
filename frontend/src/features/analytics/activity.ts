export type Day = { date: string; seconds: number; pages: number; books: number; active: boolean }
export type Favorite = { name: string; books: number }
export type Goals = {
  dailyMinutes: number | null
  monthlyPages: number | null
  annualBooks: number | null
  todaySeconds: number
  monthPages: number
  yearBooks: number
}
export type Report = {
  zone: string
  today: string
  nextMidnight: string
  summary: { books: number; undated: number; averageRating: number | null; ratings: number }
  seconds: number
  pages: number
  sessions: number
  sessionsWithPages: number
  streak: { current: number; longest: number }
  days: Day[]
  authors: Favorite[]
  genres: Favorite[]
  goals: Goals
  achievements: string[]
}
export const awards = [
  ['FIRST_BOOK', 'First finish', 'Complete your first book'],
  ['SEVEN_DAYS', 'Seven in a row', 'Read on seven consecutive days'],
  ['TEN_BOOKS', 'Ten books', 'Complete ten books'],
  ['THOUSAND_PAGES', 'A thousand pages', 'Log 1,000 pages in sessions'],
  [
    'GENRE_EXPLORER',
    'Genre explorer',
    'Complete at least three classified books spanning three genres',
  ],
]

export function duration(seconds: number) {
  const h = Math.floor(seconds / 3600),
    m = Math.floor((seconds % 3600) / 60)
  return h ? h + 'h ' + m + 'm' : m ? m + 'm' : seconds + 's'
}

export function dateLabel(date: string, options: Intl.DateTimeFormatOptions) {
  // The API sends local dates, not UTC instants. Keep the labels unchanged in every browser zone.
  return new Date(date + 'T00:00:00Z').toLocaleDateString('en', { ...options, timeZone: 'UTC' })
}

export function months(days: Day[]) {
  const groups = new Map<string, Day>()
  for (const day of days) {
    const month = day.date.slice(0, 7)
    const entry = groups.get(month) ?? {
      date: month + '-01',
      seconds: 0,
      pages: 0,
      books: 0,
      active: false,
    }
    entry.seconds += day.seconds
    entry.pages += day.pages
    entry.books += day.books
    entry.active ||= day.active
    groups.set(month, entry)
  }
  return [...groups.values()].slice(-12)
}

export function targets(goals: Goals) {
  return [
    {
      key: 'dailyMinutes',
      title: 'Daily minutes',
      value: Math.floor(goals.todaySeconds / 60),
      target: goals.dailyMinutes,
      max: 1440,
    },
    {
      key: 'monthlyPages',
      title: 'Monthly pages',
      value: goals.monthPages,
      target: goals.monthlyPages,
      max: 2147483647,
    },
    {
      key: 'annualBooks',
      title: 'Annual books',
      value: goals.yearBooks,
      target: goals.annualBooks,
      max: 2147483647,
    },
  ]
}
