import { RefreshButton } from '../../components/RefreshButton'
import { useReadiness } from '../../hooks/useReadiness'
import { checkTime } from '../../utils/time'

export function LibraryStatus() {
  const { data, isError, isPending, isFetching, refetch, dataUpdatedAt, errorUpdatedAt } =
    useReadiness()
  const message = isPending
    ? 'Checking connection…'
    : isError
      ? 'Cannot reach the library'
      : data === 'UP'
        ? 'Library connected'
        : 'Library temporarily unavailable'
  const checkedAt = Math.max(dataUpdatedAt, errorUpdatedAt)
  return (
    <section className="setting" aria-label="Library status">
      <div>
        <h2>Library status</h2>
        <p role="status">{message}</p>
        {checkedAt > 0 && <small>Last checked at {checkTime.format(checkedAt)}</small>}
      </div>
      <RefreshButton busy={isFetching} onRefresh={() => void refetch()} />
    </section>
  )
}
