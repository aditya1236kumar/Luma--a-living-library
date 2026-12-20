import { it, expect } from 'vitest'
import { duration, months, targets, dateLabel } from './activity'

it('aggregates by local month and keeps only twelve calendar months', () => {
  const days = Array.from({ length: 366 }, (_, i) => ({
    date: new Date(Date.UTC(2024, 1, 1 + i)).toISOString().slice(0, 10),
    seconds: 60,
    pages: 2,
    books: 0,
    active: true,
  }))
  const totals = months(days)
  expect(totals).toHaveLength(12)
  expect(totals[0]).toMatchObject({ date: '2024-02-01', seconds: 1740, pages: 58 })
  expect(totals.at(-1)?.date).toBe('2025-01-01')
  expect(dateLabel('2026-01-01', { month: 'short', year: 'numeric' })).toBe('Jan 2026')
})
it('does not credit an incomplete minute toward a goal and preserves unset goals', () => {
  const list = targets({
    dailyMinutes: 30,
    monthlyPages: null,
    annualBooks: 10,
    todaySeconds: 1799,
    monthPages: 80,
    yearBooks: 12,
  })
  expect(list[0].value).toBe(29)
  expect(list[1].target).toBeNull()
  expect(list[2].value).toBe(12)
  expect(duration(59)).toBe('59s')
  expect(duration(90000)).toBe('25h 0m')
})
