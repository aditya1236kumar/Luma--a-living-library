import { useQuery, type QueryClient, type QueryKey } from '@tanstack/react-query'
import { api, ApiError, messageFor } from '../auth/client'
import { useSession } from '../auth/SessionProvider'
import { shelves, type Entry, type Shelf } from './reader'

export const labels: Record<Shelf, string> = {
  'Want to read': 'Want to Read',
  Reading: 'Currently Reading',
  Finished: 'Completed',
  'On Hold': 'On Hold',
  Dropped: 'Dropped',
}
export const statuses = ['TO_READ', 'READING', 'FINISHED', 'ON_HOLD', 'DROPPED']
export type Details = {
  favorite?: boolean
  currentPage?: number | null
  totalPages?: number | null
  startedOn?: string | null
  completedOn?: string | null
  tags?: string[]
  shelfIds?: string[]
  rating?: number | null
  review?: string | null
  version?: number
}
export type Row = Details & {
  cursor?: string
  authors?: string[]
  subjects?: string[]
  workId?: string
  title: string
  author?: string
  year: number | null
  coverId: number | null
  isbn: string | null
  status: string
  percent: number
}
export type CustomShelf = { id: string; name: string; version: number }
export type Organization = { shelves: CustomShelf[]; view: 'GRID' | 'LIST' }
export function useOrganization() {
  const { user } = useSession()
  const key = ['private', user?.id, 'organization']
  const query = useQuery({
    queryKey: key,
    enabled: !!user,
    gcTime: 0,
    retry: false,
    queryFn: ({ signal }) =>
      api<Organization>('/me/library/organization', 'GET', undefined, signal),
  })
  return { ...query, key }
}

export function payload(entry: Entry) {
  const { shelf, progress, snapshot, ...rest } = entry
  void snapshot
  return { ...rest, status: statuses[shelves.indexOf(shelf)], percent: progress }
}

export function libraryError(error: unknown) {
  return error instanceof ApiError && error.status === 409
    ? 'Duplicate entry or outdated edit. Check the latest details and try again.'
    : messageFor(error)
}

// Snapshot before a write. Never recreate a private cache removed by sign-out.
export async function optimistic<T>(
  client: QueryClient,
  key: QueryKey,
  change: (before: T) => T,
  write: () => Promise<unknown>,
) {
  await client.cancelQueries({ queryKey: key, exact: true })
  const previous = client.getQueryData<T>(key)
  if (previous === undefined) throw new ApiError(409, 'Refresh your library.')
  const updated = client.setQueryData<T>(key, change(previous))
  try {
    await write()
  } catch (error) {
    if (client.getQueryData(key) === updated) client.setQueryData(key, previous)
    throw error
  } finally {
    await client.invalidateQueries({ queryKey: key, exact: true })
  }
}

export function localDate(date = new Date()) {
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
}
