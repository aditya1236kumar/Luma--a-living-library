import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { FileText, FolderOpen, Pencil, Trash2 } from 'lucide-react'
import { Button, Heading, Empty, Select } from '../components/Primitives'
import { useSession } from '../features/auth/SessionProvider'
import { api } from '../features/auth/client'
import { UploadPanel } from '../features/documents/UploadPanel'
import { DocumentDialog, type Action } from '../features/documents/DocumentDialog'
import {
  base,
  explanation,
  statuses,
  type Listing,
  type DocumentRow,
} from '../features/documents/documents'

export function DocumentsPage() {
  const { user } = useSession()
  return user ? <Workspace key={user.id} owner={user.id} /> : null
}

function Workspace({ owner }: { owner: string }) {
  const [q, setQ] = useState('')
  const [folder, setFolder] = useState('')
  const [page, setPage] = useState(0)
  const [modal, setModal] = useState<{ doc: DocumentRow; action: Action }>()
  const client = useQueryClient()
  const prefix = ['private', owner, 'documents']
  const params = new URLSearchParams({ q, folder, page: String(page) })
  const docs = useQuery({
    queryKey: [...prefix, 'list', q, folder, page],
    gcTime: 0,
    retry: false,
    queryFn: ({ signal }) => api<Listing>(base + '?' + params, 'GET', undefined, signal),
    refetchInterval: (query) =>
      query.state.data?.items.some((d) => ['UPLOADING', 'PENDING', 'PROCESSING'].includes(d.status))
        ? 2500
        : false,
  })
  const refresh = () => void client.invalidateQueries({ queryKey: prefix })
  const reset = () => {
    setQ('')
    setFolder('')
    setPage(0)
  }
  const data = docs.data
  const [limit, setLimit] = useState<number>()
  if (data && data.maxBytes !== limit) setLimit(data.maxBytes)
  const folders = [...new Set([...(data?.folders ?? []), ...(folder ? [folder] : [])])]
  return (
    <div className="wrap page documents">
      <Heading
        title="Documents"
        description="Your private workspace for papers, essays and reading notes."
      />
      {limit && (
        <UploadPanel
          folder={folder}
          limit={limit}
          onStored={() => {
            reset()
            refresh()
          }}
        />
      )}
      <datalist id="document-folders">
        {folders.map((f) => (
          <option key={f} value={f} />
        ))}
      </datalist>
      <div className="row spread document-toolbar">
        <h2>My documents</h2>
        <div className="row">
          <input
            className="field"
            type="search"
            placeholder="Search by name"
            aria-label="Search documents"
            maxLength={200}
            value={q}
            onChange={(e) => {
              setQ(e.target.value)
              setPage(0)
            }}
          />
          <Select
            label="Filter by folder"
            value={folder}
            onChange={(e) => {
              setFolder(e.target.value)
              setPage(0)
            }}
          >
            <option value="">All folders</option>
            {folders.map((f) => (
              <option key={f}>{f}</option>
            ))}
          </Select>
        </div>
      </div>
      {docs.isError ? (
        <Empty icon={FolderOpen} title="Documents unavailable">
          <Button onClick={refresh}>Try again</Button>
        </Empty>
      ) : !data ? (
        <p role="status">Loading documents…</p>
      ) : !data.items.length ? (
        <Empty icon={FileText} title={q || folder || page ? 'No matches here' : 'No documents yet'}>
          {q || folder || page ? (
            <Button onClick={reset}>Show all documents</Button>
          ) : (
            <p>Add a paper above to preview its extracted text.</p>
          )}
        </Empty>
      ) : (
        <ul className="document-list">
          {data.items.map((doc) => {
            const info = explanation(doc)
            return (
              <li key={doc.id}>
                <div className="file-icon">
                  <FileText size={26} />
                  <small>{doc.format}</small>
                </div>
                <div className="file-description">
                  <h3>{doc.label}</h3>
                  <p>
                    {doc.folder || 'Unfiled'} · {Math.ceil(doc.bytes / 1024)} KB ·{' '}
                    {new Date(doc.createdAt).toLocaleDateString()}
                    {doc.pages ? ' · ' + doc.pages + (doc.pages === 1 ? ' page' : ' pages') : ''}
                  </p>
                  <span role="status" className="file-state" data-state={doc.status}>
                    {statuses[doc.status]}
                  </span>
                  {info && <p>{info}</p>}
                </div>
                <div className="row file-actions">
                  {doc.status === 'READY' && doc.chunks > 0 && (
                    <Button
                      className="secondary"
                      onClick={() => setModal({ doc, action: 'preview' })}
                    >
                      Preview
                    </Button>
                  )}
                  {doc.retryable && (
                    <Button onClick={() => setModal({ doc, action: 'retry' })}>Retry</Button>
                  )}
                  <button
                    className="icon"
                    aria-label={'Rename or move ' + doc.label}
                    title="Rename or move"
                    onClick={() => setModal({ doc, action: 'edit' })}
                  >
                    <Pencil size={18} />
                  </button>
                  <button
                    className="icon danger"
                    aria-label={'Delete ' + doc.label}
                    title="Delete"
                    onClick={() => setModal({ doc, action: 'delete' })}
                  >
                    <Trash2 size={18} />
                  </button>
                </div>
              </li>
            )
          })}
        </ul>
      )}
      {(page > 0 || data?.more) && (
        <div className="row spread library-pages">
          <Button disabled={!page} onClick={() => setPage(page - 1)}>
            Previous
          </Button>
          <span>Page {page + 1}</span>
          <Button disabled={!data?.more} onClick={() => setPage(page + 1)}>
            Next
          </Button>
        </div>
      )}
      {modal && <DocumentDialog {...modal} close={() => setModal(undefined)} refresh={refresh} />}
    </div>
  )
}
