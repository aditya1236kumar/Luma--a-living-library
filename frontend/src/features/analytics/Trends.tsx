import { lazy, Suspense, useState, useRef, useLayoutEffect, type KeyboardEvent } from 'react'
import { dateLabel, duration, months, type Day } from './activity'

const Chart = lazy(() => import('./TrendChart'))
const metrics = { seconds: 'Minutes', pages: 'Pages', books: 'Books' }
type Metric = keyof typeof metrics

function Period({ rows, weekly, metric }: { rows: Day[]; weekly?: boolean; metric: Metric }) {
  const name = weekly ? 'Weekly activity' : 'Monthly trends'
  const labels = rows.map((d) =>
    dateLabel(d.date, weekly ? { weekday: 'short' } : { month: 'short' }),
  )
  const values = rows.map((d) =>
    metric === 'seconds' ? Number((d.seconds / 60).toFixed(2)) : d[metric],
  )
  return (
    <section className="analytics-panel">
      <h3>{name}</h3>
      <p>
        {weekly ? 'Last seven days' : 'Last 12 months, including this month'} · {metrics[metric]}
      </p>
      {values.some(Boolean) ? (
        <Suspense fallback={<p role="status">Loading chart…</p>}>
          <Chart labels={labels} values={values} unit={metrics[metric]} />
        </Suspense>
      ) : (
        <p className="trend-none">No {metrics[metric].toLowerCase()} recorded in this period.</p>
      )}
      <details>
        <summary>View {weekly ? 'daily' : 'monthly'} totals</summary>
        <table>
          <caption className="sr-only">{name}</caption>
          <thead>
            <tr>
              <th scope="col">Period</th>
              <th scope="col">Time</th>
              <th scope="col">Pages</th>
              <th scope="col">Books</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((d) => (
              <tr key={d.date}>
                <th scope="row">
                  {dateLabel(
                    d.date,
                    weekly
                      ? { month: 'short', day: 'numeric' }
                      : { month: 'short', year: 'numeric' },
                  )}
                </th>
                <td>{duration(d.seconds)}</td>
                <td>{d.pages}</td>
                <td>{d.books}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </section>
  )
}

export function Trends({ days }: { days: Day[] }) {
  const [metric, setMetric] = useState<Metric>('seconds')
  return (
    <>
      <div className="row spread">
        <h2>Reading rhythm</h2>
        <div className="row" role="group" aria-label="Chart metric">
          {(Object.keys(metrics) as Metric[]).map((k) => (
            <button
              key={k}
              className="pill"
              aria-pressed={metric === k}
              onClick={() => setMetric(k)}
            >
              {metrics[k]}
            </button>
          ))}
        </div>
      </div>
      <div className="analytics-pair">
        <Period rows={days.slice(-7)} weekly metric={metric} />
        <Period rows={months(days)} metric={metric} />
      </div>
    </>
  )
}

const dayFormat = new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeZone: 'UTC' })
function description(day: Day) {
  return (
    dayFormat.format(new Date(day.date + 'T00:00Z')) +
    ' · ' +
    (day.active
      ? duration(day.seconds) + ' logged · ' + day.pages + ' pages · ' + day.books + ' completed'
      : 'No recorded activity')
  )
}

export function Heatmap({ days }: { days: Day[] }) {
  const [index, setIndex] = useState(days.length - 1)
  const grid = useRef<HTMLDivElement>(null)
  const offset = (new Date(days[0].date + 'T00:00Z').getUTCDay() + 6) % 7
  useLayoutEffect(() => {
    const el = grid.current!
    el.scrollLeft = el.scrollWidth
  }, [])
  function move(e: KeyboardEvent<HTMLButtonElement>, i: number) {
    const offsets: Record<string, number> = {
      ArrowUp: -1,
      ArrowDown: 1,
      ArrowRight: 7,
      ArrowLeft: -7,
      Home: -i,
      End: days.length - i - 1,
    }
    if (!Object.hasOwn(offsets, e.key)) return
    e.preventDefault()
    const next = Math.max(0, Math.min(days.length - 1, i + offsets[e.key]))
    grid.current?.querySelectorAll('button')[next].focus()
  }
  return (
    <section className="analytics-panel">
      <h3>Activity heatmap</h3>
      <p>Last 365 days · Each column starts Monday. Use arrow keys to inspect dates.</p>
      <div className="reading-heat" ref={grid} role="group" aria-label="Reading activity by date">
        {Array.from({ length: offset }, (_, i) => (
          <span key={i} />
        ))}
        {days.map((d, i) => (
          <button
            key={d.date}
            data-level={!d.active ? 0 : d.seconds >= 3600 ? 3 : d.seconds >= 1800 ? 2 : 1}
            tabIndex={index === i ? 0 : -1}
            title={description(d)}
            aria-label={description(d)}
            onClick={() => setIndex(i)}
            onFocus={() => setIndex(i)}
            onKeyDown={(e) => move(e, i)}
          />
        ))}
      </div>
      <div className="row spread heat-key">
        <span>{description(days[index])}</span>
        <small>
          <i data-level="0" />
          None <i data-level="1" />
          Active <i data-level="2" />
          30m+ <i data-level="3" />
          1h+
        </small>
      </div>
    </section>
  )
}
