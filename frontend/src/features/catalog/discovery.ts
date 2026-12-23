import { useQuery } from '@tanstack/react-query'
import type { Book } from './catalog'

export type Edition = {
  id: string | null
  title: string | null
  isbn: string | null
  date: string | null
  publisher: string | null
  pages: number | null
  languages: string[]
  archiveId: string | null
}
export type Work = {
  subjects?: string[]
  id: string
  title: string
  authors: string[]
  year: number | null
  coverId: number | null
  editionCount: number | null
  languages: string[]
  edition: Edition
}
export type Page = {
  books: Work[]
  total: number | null
  totalRelation: 'unknown' | 'exact' | 'estimated'
  returned: number
  page: number
  limit: number
  hasNext: boolean
}
export type Detail = {
  book: Work
  description: string | null
  subjects: string[]
  partial: boolean
}
export type ResponseData<T> = { provider: string; cached: boolean; data: T }
export const workId = /^OL[0-9]{1,15}W$/
export const isbn = /^(?:97[89][0-9]{10}|[0-9]{9}[0-9X])$/
export function asBook(work: Work, selectedIsbn?: string): Book {
  return {
    workId: work.id,
    title: work.title,
    author: work.authors.join(', ') || 'Unknown author',
    authors: work.authors,
    subjects: work.subjects,
    isbn: work.edition?.isbn ?? '',
    year: work.year,
    genre: '',
    summary: '',
    coverId: work.coverId,
    selectedIsbn: selectedIsbn && isbn.test(selectedIsbn) ? selectedIsbn : undefined,
  }
}
export function countLabel(page: Page) {
  const offset = (page.page - 1) * page.limit
  const first = (offset + 1).toLocaleString()
  const last = (offset + page.returned).toLocaleString()
  let shown = '0 shown'
  if (page.returned === 1) shown = 'Result ' + first
  if (page.returned > 1) shown = `Results ${first}–${last}`
  if (page.total === null || page.totalRelation === 'unknown') return shown + ' · Total unavailable'
  const qualifier = page.totalRelation === 'estimated' ? 'about ' : ''
  return shown + ' of ' + qualifier + page.total.toLocaleString()
}
export function searchParams(params: URLSearchParams) {
  const clean = new URLSearchParams()
  for (const name of ['q', 'field', 'genre', 'year', 'language', 'sort', 'page']) {
    const value = params.get(name)?.trim()
    if (value) clean.set(name, value)
  }
  return clean
}
export class DiscoveryError extends Error {}
export async function discover<T>(path: string, signal: AbortSignal): Promise<ResponseData<T>> {
  const response = await fetch('/api/v1/' + path, {
    signal: AbortSignal.any([signal, AbortSignal.timeout(30000)]),
    credentials: 'omit',
  })
  const json = await response.json().catch(() => null)
  if (!response.ok)
    throw new DiscoveryError(
      json?.detail || 'The catalog service is unavailable. Please try again.',
    )
  if (!json?.data || json.provider !== 'openlibrary' || typeof json.cached !== 'boolean')
    throw new DiscoveryError('Unexpected catalog response.')
  return json
}
export function useDiscovery<T>(path: string, enabled = true) {
  return useQuery({
    queryKey: ['discovery', path],
    queryFn: ({ signal }) => discover<T>(path, signal),
    enabled,
    retry: false,
    gcTime: 0,
    staleTime: 60000,
    refetchOnWindowFocus: false,
  })
}
export function searchMessage(error: Error) {
  return error instanceof DiscoveryError
    ? error.message
    : 'The catalog could not be reached. Check your connection and try again.'
}
export function readingUrl(id: string | null) {
  return id && /^[A-Za-z0-9_-]{1,100}$/.test(id) ? 'https://archive.org/details/' + id : null
}
