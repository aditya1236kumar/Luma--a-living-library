import { RefreshCw } from 'lucide-react'
import { Button } from './Primitives'
export function RefreshButton({ busy, onRefresh }: { busy: boolean; onRefresh: () => void }) {
  return (
    <Button className="secondary" onClick={onRefresh} disabled={busy}>
      <RefreshCw size={16} />
      {busy ? 'Checking…' : 'Check again'}
    </Button>
  )
}
