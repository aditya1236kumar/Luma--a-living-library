import { useState, type FormEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { Check, Target, Award } from 'lucide-react'
import { Button, Dialog } from '../../components/Primitives'
import { api, messageFor } from '../auth/client'
import { awards, duration, targets, type Report, type Favorite } from './activity'
import { Heatmap, Trends } from './Trends'

const path = '/me/analytics'
export function Analytics({ owner }: { owner: string }) {
  const zone = Intl.DateTimeFormat().resolvedOptions().timeZone
  const query = '?zone=' + encodeURIComponent(zone)
  const report = useQuery({
    queryKey: ['private', owner, 'analytics', zone],
    gcTime: 0,
    retry: false,
    queryFn: ({ signal }) => api<Report>(path + query, 'GET', undefined, signal),
    refetchInterval: (q) => {
      const next = q.state.data?.nextMidnight
      return next ? Math.min(3600000, Math.max(30000, Date.parse(next) - Date.now() + 1000)) : false
    },
  })
  const [editing, setEditing] = useState<Report>()
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  if (report.isPending) return <p role="status">Loading reading activity…</p>
  if (report.isError)
    return (
      <p role="alert">
        {messageFor(report.error)}{' '}
        <Button onClick={() => void report.refetch()}>Retry analytics</Button>
      </p>
    )
  const data = report.data
  const { summary, streak } = data
  const started = data.sessions > 0 || summary.books > 0 || summary.ratings > 0
  async function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (!editing || saving) return
    const input = new FormData(e.currentTarget)
    const values = Object.fromEntries(
      targets(editing.goals).map(({ key }) => [
        key,
        input.get(key) ? Number(input.get(key)) : null,
      ]),
    )
    setSaving(true)
    setError('')
    try {
      await api(path + '/goals', 'PUT', { year: Number(editing.today.slice(0, 4)), ...values })
      await report.refetch()
      setEditing(undefined)
      setNotice('Reading goals saved.')
    } catch (e) {
      setError(messageFor(e))
    } finally {
      setSaving(false)
    }
  }
  const totals = [
    [
      'Books completed',
      summary.books,
      summary.undated ? summary.undated + ' without a date' : 'All saved completions',
    ],
    [
      'Pages read',
      data.sessionsWithPages ? data.pages.toLocaleString() : '—',
      data.sessions
        ? 'Sessions with pages · ' + data.sessionsWithPages + ' / ' + data.sessions
        : 'No sessions logged',
    ],
    ['Reading time', data.sessions ? duration(data.seconds) : '—', 'Overlapping time counted once'],
    [
      'Current streak',
      streak.current + ' ' + (streak.current === 1 ? 'day' : 'days'),
      'Longest · ' + streak.longest + (streak.longest === 1 ? ' day' : ' days'),
    ],
    [
      'Average rating',
      summary.averageRating === null ? '—' : summary.averageRating + ' / 5',
      summary.ratings + (summary.ratings === 1 ? ' rated book' : ' rated books'),
    ],
  ]
  return (
    <div className="analytics">
      <div className="row spread">
        <p className="eyebrow">All recorded activity · {data.zone}</p>
        <Button
          onClick={() => {
            setEditing(data)
            setError('')
            setNotice('')
          }}
        >
          <Target size={17} />
          Set reading goals
        </Button>
      </div>
      {!started && (
        <section className="analytics-panel">
          <h2>Your reading story starts here</h2>
          <p>Save a book and add your first session or completion. You can set goals today.</p>
          <Link className="text-link" to="/library">
            Open my library
          </Link>
        </section>
      )}
      {started && (
        <dl className="reading-totals">
          {totals.map(([label, value, note]) => (
            <div key={label}>
              <dt>{label}</dt>
              <dd>{value}</dd>
              <dd>{note}</dd>
            </div>
          ))}
        </dl>
      )}
      <details className="how-to">
        <summary>How to record activity</summary>
        <p>
          In My library, edit a saved book and choose Notes, bookmarks &amp; sessions → Sessions.
          Enter a start and end time and the pages you read. A page position alone adds no pages.
          Session pages count on the last active day.
        </p>
        <p>
          Sessions and dated completions count toward streaks. Yesterday’s streak stays current
          until today ends. Add a completion date to count the book toward your annual challenge.
          Removing a book also removes its activity.
        </p>
      </details>
      <section className="goal-section">
        <h2>Reading goals</h2>
        <div role="status">{notice}</div>
        <div className="reading-goals">
          {targets(data.goals).map(({ key, value, target, title }) => (
            <div className="analytics-panel" key={key}>
              <h3>{title}</h3>
              <p>
                {key === 'dailyMinutes'
                  ? 'Today'
                  : key === 'monthlyPages'
                    ? 'This month'
                    : data.today.slice(0, 4) + ' challenge'}
              </p>
              {target !== null ? (
                <>
                  <progress max={target} value={Math.min(value, target)} aria-label={title} />
                  <strong>
                    {value.toLocaleString()} / {target.toLocaleString()}
                  </strong>
                  {value >= target && <span> · Goal met</span>}
                </>
              ) : (
                <p>No target set</p>
              )}
            </div>
          ))}
        </div>
      </section>
      {editing && (
        <Dialog
          title="Reading goals"
          onClose={() => {
            if (!saving) setEditing(undefined)
          }}
        >
          <form className="reader-form" onSubmit={save}>
            <p>
              Daily and monthly targets repeat. Your book challenge runs through December{' '}
              {editing.today.slice(0, 4)}. Leave a field blank to clear its goal.
            </p>
            {targets(editing.goals).map(({ key, title, target, max }) => (
              <label key={key}>
                {title}
                <input
                  className="field"
                  name={key}
                  defaultValue={target ?? ''}
                  type="number"
                  min="1"
                  max={max}
                />
              </label>
            ))}
            {error && <p role="alert">{error}</p>}
            <Button type="submit" disabled={saving}>
              Save goals
            </Button>
          </form>
        </Dialog>
      )}
      {data.days.some((day) => day.active) ? (
        <>
          <Trends days={data.days} />
          <Heatmap days={data.days.slice(-365)} />
        </>
      ) : (
        <p>
          No recent dated activity yet. Add a session or a completion date to see trends and your
          heatmap.
        </p>
      )}
      <div className="analytics-pair">
        <Favorites title="Favorite genres" items={data.genres} />
        <Favorites title="Favorite authors" items={data.authors} />
      </div>
      <section>
        <h2>Achievements</h2>
        <p>Based on the activity currently in your library.</p>
        <ul className="reading-awards">
          {awards.map(([id, name, hint]) => {
            const earned = data.achievements.includes(id)
            return (
              <li key={id} className={earned ? 'earned' : ''}>
                {earned ? <Check size={19} /> : <Award size={19} />}
                <strong>{name}</strong>
                <small>
                  {earned ? 'Earned · ' : ''}
                  {hint}
                </small>
              </li>
            )
          })}
        </ul>
      </section>
      <h2>Your shelves</h2>
    </div>
  )
}

function Favorites({ title, items }: { title: string; items: Favorite[] }) {
  return (
    <section className="analytics-panel">
      <h3>{title}</h3>
      <p>Books marked as favorites or rated 4–5 stars</p>
      {items.length ? (
        <ol>
          {items.map((entry) => (
            <li key={entry.name} className="row spread">
              <span>{entry.name}</span>
              <strong>
                {entry.books} {entry.books === 1 ? 'book' : 'books'}
              </strong>
            </li>
          ))}
        </ol>
      ) : (
        <p>No matching books with known {title.split(' ')[1]} yet.</p>
      )}
    </section>
  )
}
