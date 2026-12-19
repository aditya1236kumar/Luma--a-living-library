import { useState, type FormEvent } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { Pencil, Trash2 } from 'lucide-react'
import { Button, Dialog } from '../../components/Primitives'
import { api } from '../auth/client'
import {
  libraryError,
  optimistic,
  useOrganization,
  type CustomShelf,
  type Organization,
} from './library'

export function ShelfManager({
  close,
  deleted,
}: {
  close: () => void
  deleted: (id: string) => void
}) {
  const org = useOrganization()
  const client = useQueryClient()
  const [edit, setEdit] = useState<CustomShelf>()
  const [name, setName] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  function select(s?: CustomShelf) {
    setEdit(s)
    setName(s?.name ?? '')
    setError('')
  }
  async function change(s?: CustomShelf, remove = false) {
    if (remove && !window.confirm('Delete this shelf? Its books will stay in My library.')) return
    setBusy(true)
    setError('')
    try {
      await optimistic<Organization>(
        client,
        org.key,
        (before) => {
          const shelves = before.shelves.filter((i) => i.id !== s?.id)
          if (!remove) shelves.push({ id: s?.id ?? 'pending', name, version: s?.version ?? 0 })
          return { ...before, shelves }
        },
        () =>
          api(
            '/me/library/shelves' + (s ? '/' + s.id + '?version=' + s.version : ''),
            remove ? 'DELETE' : s ? 'PUT' : 'POST',
            remove ? undefined : { name },
          ),
      )
      if (remove && s) {
        deleted(s.id)
        await client.invalidateQueries({ queryKey: ['private', org.key[1], 'library'] })
      }
      select()
    } catch (e) {
      setError(libraryError(e))
    } finally {
      setBusy(false)
    }
  }
  function submit(e: FormEvent) {
    e.preventDefault()
    void change(edit)
  }
  return (
    <Dialog title="Manage shelves" onClose={close}>
      <form onSubmit={submit} className="reader-form">
        <label>
          {edit ? 'Rename shelf' : 'New shelf'}
          <input
            className="field"
            required
            maxLength={100}
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder="Shelf name"
          />
        </label>
        <div className="row">
          <Button type="submit" disabled={busy || !org.data || !name.trim()}>
            {edit ? 'Save name' : 'Create shelf'}
          </Button>
          {edit && (
            <Button className="secondary" onClick={() => select()}>
              Cancel
            </Button>
          )}
        </div>
        {error && <p role="alert">{error}</p>}
      </form>
      {org.data?.shelves.map((s) => (
        <div className="row spread custom-name" key={s.id}>
          <span>{s.name}</span>
          <div className="row">
            <button
              className="icon"
              disabled={busy}
              aria-label={'Rename ' + s.name}
              onClick={() => select(s)}
            >
              <Pencil size={17} />
            </button>
            <button
              className="icon danger"
              disabled={busy}
              aria-label={'Delete ' + s.name}
              onClick={() => void change(s, true)}
            >
              <Trash2 size={17} />
            </button>
          </div>
        </div>
      ))}
    </Dialog>
  )
}
