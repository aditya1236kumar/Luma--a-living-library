import { useState, type FormEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Button, Dialog } from '../../components/Primitives'
import { api, messageFor } from '../auth/client'
import { useSession } from '../auth/SessionProvider'
import { base, type DocumentRow, type Passage } from './documents'

export type Action = 'edit' | 'delete' | 'preview' | 'retry'
type Props = { doc: DocumentRow; action: Action; close: () => void; refresh: () => void }

function Preview({ doc }: { doc: DocumentRow }) {
  const { user } = useSession()
  const [offset, setOffset] = useState(0)
  const passages = useQuery({
    queryKey: ['private', user?.id, 'documents', doc.id, offset],
    gcTime: 0,
    retry: false,
    queryFn: ({ signal }) =>
      api<Passage[]>(
        base + '/' + doc.id + '/chunks?size=1&page=' + offset,
        'GET',
        undefined,
        signal,
      ),
  })
  const part = passages.data?.[0]
  return (
    <>
      <p>{doc.label}</p>
      {passages.isPending ? (
        <p role="status">Loading text…</p>
      ) : !part ? (
        <p role="alert">Preview unavailable. Refresh your documents.</p>
      ) : (
        <>
          <div className="row spread muted" role="status">
            <span>Page {part.page}</span>
            <span>
              Passage {part.index + 1} of {doc.chunks}
            </span>
          </div>
          <p className="passage">{part.content}</p>
        </>
      )}
      <div className="row spread">
        <Button className="secondary" disabled={offset === 0} onClick={() => setOffset(offset - 1)}>
          Previous
        </Button>
        <Button disabled={offset + 1 >= doc.chunks} onClick={() => setOffset(offset + 1)}>
          Next
        </Button>
      </div>
      <small>Adjacent passages may overlap. Only extracted text appears here.</small>
    </>
  )
}

const titles = {
  edit: 'Organize document',
  delete: 'Delete document?',
  retry: 'Retry extraction?',
  preview: 'Text preview',
}
export function DocumentDialog({ doc, action, close, refresh }: Props) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const data = new FormData(e.currentTarget)
    const path = base + '/' + doc.id
    const version = '?version=' + doc.version
    setBusy(true)
    try {
      if (action === 'delete') await api(path + version, 'DELETE')
      if (action === 'edit')
        await api(path, 'PUT', {
          label: data.get('label'),
          folder: data.get('folder'),
          version: doc.version,
        })
      if (action === 'retry') await api(path + '/retry' + version, 'POST')
      close()
    } catch (e) {
      setError(messageFor(e))
      setBusy(false)
    } finally {
      refresh()
    }
  }
  return (
    <Dialog title={titles[action]} onClose={close}>
      {action === 'preview' ? (
        <Preview doc={doc} />
      ) : (
        <form className="document-form" onSubmit={submit}>
          {action === 'edit' ? (
            <>
              <label>
                Document name
                <input
                  className="field"
                  required
                  maxLength={255}
                  name="label"
                  defaultValue={doc.label}
                />
              </label>
              <label>
                Folder
                <input
                  className="field"
                  list="document-folders"
                  maxLength={80}
                  name="folder"
                  defaultValue={doc.folder}
                  placeholder="Leave blank to unfile"
                />
              </label>
            </>
          ) : (
            <p>
              {doc.label} —{' '}
              {action === 'delete'
                ? 'This permanently removes the document, its passages and any conversations that used it. The stored file is queued for deletion.'
                : 'Luma will process the stored copy again.'}
            </p>
          )}
          {error && <p role="alert">{error}</p>}
          <div className="row spread">
            <Button className="secondary" onClick={close}>
              Cancel
            </Button>
            <Button type="submit" disabled={busy}>
              {action === 'edit'
                ? 'Save changes'
                : action === 'delete'
                  ? 'Delete document'
                  : 'Retry processing'}
            </Button>
          </div>
        </form>
      )}
    </Dialog>
  )
}
