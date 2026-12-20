import { useState, type FormEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Button } from '../../components/Primitives'
import { api } from '../auth/client'
import { useSession } from '../auth/SessionProvider'
import { libraryError, optimistic } from './library'

const kinds = { notes: 'Notes', bookmarks: 'Bookmarks', sessions: 'Sessions' }
type Kind = keyof typeof kinds
type Props = { bookId: string; total?: number | null }
type Item = {
  id: string
  version: number
  body?: string
  pageNumber?: number
  startedAt?: string
  endedAt?: string
  pagesRead?: number | null
}

export function Journal(props: Props) {
  const [kind, setKind] = useState<Kind>('notes')
  return (
    <div className="reader-form">
      <div className="journal-tabs" role="group" aria-label="Journal entries">
        {(Object.keys(kinds) as Kind[]).map((k) => (
          <button key={k} className="pill" aria-pressed={kind === k} onClick={() => setKind(k)}>
            {kinds[k]}
          </button>
        ))}
      </div>
      <JournalItems key={kind} {...props} kind={kind} />
    </div>
  )
}

function localTime(value?: string) {
  if (!value) return ''
  const date = new Date(value)
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 19)
}

function JournalItems({ bookId, total, kind }: Props & { kind: Kind }) {
  const { user } = useSession()
  const [page, setPage] = useState(0)
  const [editing, setEditing] = useState<Item>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const client = useQueryClient()
  const path = '/me/library/' + bookId + '/journal/' + kind
  const prefix = ['private', user?.id, path]
  const key = [...prefix, page]
  const items = useQuery({
    queryKey: key,
    queryFn: ({ signal }) => api<Item[]>(path + '?size=10&page=' + page, 'GET', undefined, signal),
    retry: false,
    gcTime: 0,
  })
  async function commit(item?: Item, data?: Partial<Item>) {
    setError('')
    setBusy(true)
    try {
      await optimistic<Item[]>(
        client,
        key,
        (rows) => {
          if (!data) return rows.filter((row) => row.id !== item?.id)
          if (item) return rows.map((row) => (row.id === item.id ? { ...item, ...data } : row))
          return [{ ...data, id: 'pending', version: 0 }, ...rows]
        },
        () =>
          api(
            path + (item ? '/' + item.id + '?version=' + item.version : ''),
            !data ? 'DELETE' : item ? 'PUT' : 'POST',
            data,
          ),
      )
      if (kind === 'sessions')
        await client.invalidateQueries({ queryKey: ['private', user?.id, 'analytics'] })
      setEditing(undefined)
      if (!item) setPage(0)
      if (!data && items.data?.length === 1) setPage(Math.max(0, page - 1))
      return true
    } catch (e) {
      setError(libraryError(e))
      return false
    } finally {
      setBusy(false)
    }
  }
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = e.currentTarget
    const data = new FormData(form)
    let values: Partial<Item>
    if (kind === 'notes') values = { body: String(data.get('body')).trim() }
    else if (kind === 'bookmarks') values = { pageNumber: Number(data.get('page')) }
    else {
      const time = (key: string, previous?: string) => {
        const raw = String(data.get(key))
        const normalized = raw.length === 16 ? raw + ':00' : raw
        // Preserve an existing instant during the repeated fall-back hour.
        const date =
          previous && localTime(previous) === normalized ? new Date(previous) : new Date(raw)
        return Number.isFinite(date.getTime()) && localTime(date.toISOString()) === normalized
          ? date
          : undefined
      }
      const start = time('start', editing?.startedAt)
      const end = time('end', editing?.endedAt)
      if (!start || !end) {
        setError('Choose valid local times outside a skipped daylight-saving hour.')
        return
      }
      if (!(start < end && end <= new Date())) {
        setError('Choose a positive session duration ending in the past.')
        return
      }
      values = {
        startedAt: start.toISOString(),
        endedAt: end.toISOString(),
        pagesRead: data.get('pages') ? Number(data.get('pages')) : null,
      }
    }
    if (await commit(editing, values)) form.reset()
  }
  return (
    <>
      <form className="reader-form" key={editing?.id ?? 'new'} onSubmit={submit}>
        {kind === 'notes' ? (
          <label>
            Personal note
            <textarea
              required
              name="body"
              className="field"
              rows={3}
              maxLength={10000}
              defaultValue={editing?.body}
            />
          </label>
        ) : kind === 'bookmarks' ? (
          <label>
            Bookmark page
            <input
              required
              type="number"
              name="page"
              min="1"
              max={total ?? 2147483647}
              className="field"
              defaultValue={editing?.pageNumber}
            />
          </label>
        ) : (
          <>
            <label>
              Session start
              <input
                className="field"
                type="datetime-local"
                name="start"
                step="1"
                required
                defaultValue={localTime(editing?.startedAt)}
              />
            </label>
            <label>
              Session end
              <input
                className="field"
                type="datetime-local"
                name="end"
                step="1"
                required
                defaultValue={localTime(editing?.endedAt)}
              />
            </label>
            <small>
              Times use {Intl.DateTimeFormat().resolvedOptions().timeZone}. New entries use the
              earlier occurrence of a repeated hour.
            </small>
            <label>
              Pages read this session (optional)
              <input
                className="field"
                type="number"
                name="pages"
                min="1"
                max="2147483647"
                defaultValue={editing?.pagesRead ?? ''}
              />
            </label>
            <small>Enter the number you read, not your current page. Leave blank if unknown.</small>
          </>
        )}
        {error && <p role="alert">{error}</p>}
        <div className="row">
          <Button type="submit" disabled={busy || !items.data}>
            {editing
              ? 'Save entry'
              : kind === 'notes'
                ? 'Add note'
                : kind === 'bookmarks'
                  ? 'Add bookmark'
                  : 'Log session'}
          </Button>
          {editing && (
            <Button className="secondary" onClick={() => setEditing(undefined)}>
              Cancel
            </Button>
          )}
        </div>
      </form>
      {items.isPending ? (
        <p role="status">Loading…</p>
      ) : items.isError ? (
        <Button onClick={() => void items.refetch()}>Retry loading journal</Button>
      ) : !items.data.length ? (
        <p>No entries on this page.</p>
      ) : (
        items.data.map((item) => (
          <article key={item.id} className="journal-item">
            <p>
              {item.body ??
                (item.pageNumber
                  ? 'Page ' + item.pageNumber
                  : new Date(item.startedAt!).toLocaleString() +
                    ' · ' +
                    Math.round((Date.parse(item.endedAt!) - Date.parse(item.startedAt!)) / 60000) +
                    ' min' +
                    (item.pagesRead ? ' · ' + item.pagesRead + ' pages' : ''))}
            </p>
            <div className="row">
              <button
                className="text-link"
                disabled={busy}
                onClick={() => {
                  setError('')
                  setEditing(item)
                }}
              >
                Edit
              </button>
              <button
                className="text-link danger"
                disabled={busy}
                onClick={() => {
                  if (window.confirm('Delete this journal entry?')) void commit(item)
                }}
              >
                Delete
              </button>
            </div>
          </article>
        ))
      )}
      {(page > 0 || items.data?.length === 10) && (
        <div className="row spread">
          <Button disabled={busy || !page} onClick={() => setPage(page - 1)}>
            Previous
          </Button>
          <Button disabled={busy || items.data?.length !== 10} onClick={() => setPage(page + 1)}>
            Next
          </Button>
        </div>
      )}
    </>
  )
}
