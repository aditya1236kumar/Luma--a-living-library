import { useState, useEffect, useRef, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Sparkles, Plus, Trash2, ArrowUp, Files } from 'lucide-react'
import { Button, Heading, Empty } from '../components/Primitives'
import { useSession } from '../features/auth/SessionProvider'
import { api, messageFor } from '../features/auth/client'
import {
  ask,
  base,
  tasks,
  type Workspace,
  type Thread,
  type Task,
  type History,
} from '../features/ai/research'
import { Turn } from '../features/ai/Turn'

export function AskPage() {
  const { user } = useSession()
  return user ? <Research key={user.id} owner={user.id} /> : null
}

function Research({ owner }: { owner: string }) {
  const [id, setId] = useState<string>()
  const [docs, setDocs] = useState<string[]>([])
  const [question, setQuestion] = useState('')
  const [task, setTask] = useState<Task>('ASK')
  const [error, setError] = useState('')
  const [draft, setDraft] = useState('')
  const [waiting, setWaiting] = useState(false)
  const [page, setPage] = useState(0)
  const abort = useRef<AbortController | null>(null)
  const client = useQueryClient()
  const prefix = ['private', owner, 'research']
  const options = { retry: false, gcTime: 0 }
  const settings = useQuery({
    ...options,
    queryKey: [...prefix, 'settings'],
    queryFn: ({ signal }) => api<Workspace>(base, 'GET', undefined, signal),
    refetchInterval: (query) =>
      query.state.data?.sources.some((s) => ['QUEUED', 'INDEXING'].includes(s.state))
        ? 3500
        : false,
  })
  const threads = useQuery({
    ...options,
    queryKey: [...prefix, 'chats', page],
    queryFn: ({ signal }) =>
      api<Thread[]>(base + '/conversations?page=' + page, 'GET', undefined, signal),
  })
  const thread = useQuery({
    ...options,
    queryKey: [...prefix, 'thread', id],
    enabled: !!id,
    queryFn: ({ signal }) => api<History>(base + '/conversations/' + id, 'GET', undefined, signal),
  })
  const workspace = settings.data
  const selected = id ? (thread.data?.conversation.documents ?? []) : docs
  const valid =
    selected.length > 0 &&
    selected.every((key) => workspace?.sources.some((s) => s.id === key && s.state === 'INDEXED'))
  const enabled = !!workspace?.enabled && workspace.used < workspace.limit
  const canAsk =
    valid &&
    enabled &&
    !waiting &&
    (task !== 'COMPARE' || selected.length > 1) &&
    (task !== 'ASK' || question.trim())
  const refresh = () => client.invalidateQueries({ queryKey: prefix })
  const bottom = useRef<HTMLDivElement>(null)
  useEffect(() => () => abort.current?.abort(), [])
  useEffect(() => {
    if (id && thread.data) bottom.current?.scrollIntoView({ block: 'nearest' })
  }, [thread.data, id])
  function open(next?: string) {
    setId(next)
    setDocs([])
    setError('')
    setQuestion('')
    setTask('ASK')
    setDraft('')
  }
  async function send(e: FormEvent) {
    e.preventDefault()
    if (!canAsk) return
    const controller = new AbortController()
    abort.current = controller
    setWaiting(true)
    setError('')
    setDraft('')
    try {
      const chat = await ask(
        { question: question.trim(), task, documents: selected, conversationId: id },
        (delta) => setDraft((v) => v + delta),
        controller.signal,
      )
      setPage(0)
      setId(chat)
      setQuestion('')
      setTask('ASK')
    } catch (e) {
      setError(
        controller.signal.aborted
          ? 'Stopped. Refresh history to check for a completed turn.'
          : messageFor(e),
      )
    } finally {
      await refresh()
      setWaiting(false)
      setDraft('')
    }
  }
  async function action(path: string, method: 'DELETE' | 'POST') {
    setError('')
    try {
      await api(base + path, method)
      if (method === 'DELETE') {
        open()
        setPage(0)
      }
    } catch (e) {
      setError(messageFor(e))
    } finally {
      void refresh()
    }
  }
  return (
    <div className="wrap page research">
      <Heading title="Ask Luma" description="Research your documents with page-level sources.">
        <Link className="btn secondary" to="/documents">
          <Files size={17} />
          Documents
        </Link>
      </Heading>
      <div className="research-layout">
        <aside>
          <Button disabled={waiting} onClick={() => open()}>
            <Plus size={17} />
            New conversation
          </Button>
          <h2>Sources</h2>
          {settings.isPending ? (
            <p role="status">Checking index…</p>
          ) : settings.isError ? (
            <Button onClick={() => void settings.refetch()}>Retry loading index</Button>
          ) : !workspace?.enabled ? (
            <p>AI providers haven’t been configured.</p>
          ) : !workspace.sources.length ? (
            <Link className="text-link" to="/documents">
              Upload a document
            </Link>
          ) : (
            <>
              <p>
                {id
                  ? 'Start a new chat to change sources.'
                  : 'Choose up to five indexed documents.'}
              </p>
              {workspace.sources.map((s) => (
                <div key={s.id}>
                  <label className="source-pick">
                    <input
                      disabled={
                        waiting ||
                        !!id ||
                        s.state !== 'INDEXED' ||
                        (!selected.includes(s.id) && selected.length >= 5)
                      }
                      type="checkbox"
                      checked={selected.includes(s.id)}
                      onChange={(e) =>
                        setDocs(e.target.checked ? [...docs, s.id] : docs.filter((v) => v !== s.id))
                      }
                    />
                    <span>
                      {s.label}
                      <small>
                        {s.state === 'INDEXED'
                          ? 'Indexed'
                          : s.state === 'LIMITED'
                            ? 'Daily indexing limit reached'
                            : s.state === 'FAILED'
                              ? 'Indexing failed'
                              : 'Indexing ' + s.indexed + ' / ' + s.chunks}
                      </small>
                    </span>
                  </label>
                  {s.state === 'FAILED' && (
                    <button
                      className="text-link"
                      onClick={() => void action('/sources/' + s.id + '/retry', 'POST')}
                    >
                      Retry indexing
                    </button>
                  )}
                </div>
              ))}
            </>
          )}
          <h2>History</h2>
          {threads.isError ? (
            <button className="text-link" onClick={() => void threads.refetch()}>
              Retry history
            </button>
          ) : threads.data?.length === 0 ? (
            <p>No conversations here yet.</p>
          ) : (
            threads.data?.map((t) => (
              <button
                key={t.id}
                className="chat-link"
                aria-pressed={t.id === id}
                disabled={waiting}
                onClick={() => open(t.id)}
              >
                {t.title}
              </button>
            ))
          )}
          {(page > 0 || threads.data?.length === 30) && (
            <div className="row spread">
              <button disabled={!page} onClick={() => setPage(page - 1)}>
                Previous
              </button>
              <button disabled={threads.data?.length !== 30} onClick={() => setPage(page + 1)}>
                Next
              </button>
            </div>
          )}
        </aside>
        <section aria-label="Document research">
          {id ? (
            <>
              <div className="row spread">
                <h2>{thread.data?.conversation.title ?? 'Conversation'}</h2>
                <button
                  className="icon danger"
                  aria-label="Delete conversation"
                  disabled={waiting}
                  onClick={() => {
                    if (window.confirm('Permanently delete this conversation?'))
                      void action('/conversations/' + id, 'DELETE')
                  }}
                >
                  <Trash2 size={18} />
                </button>
              </div>
              {thread.isPending ? (
                <p>Loading conversation…</p>
              ) : thread.isError ? (
                <p role="alert">
                  This conversation is unavailable. It may have been removed with a document.
                </p>
              ) : (
                thread.data.messages.map((m) => <Turn key={m.id} message={m} />)
              )}
            </>
          ) : (
            <Empty icon={Sparkles} title="What would you like to understand?">
              <p>
                Choose sources, then ask a question or select a study tool. Luma uses selected
                passages only. Check the cited text before relying on an answer.
              </p>
            </Empty>
          )}
          {waiting && (
            <div role="status" className="answer-turn">
              <p>{draft || 'Looking for evidence…'}</p>
            </div>
          )}
          {error && <p role="alert">{error}</p>}
          <div ref={bottom} />
          <form onSubmit={send} className="research-form">
            <div className="row" role="group" aria-label="Research tool">
              {(Object.keys(tasks) as Task[]).map((t) => (
                <button
                  type="button"
                  key={t}
                  disabled={waiting}
                  className="pill"
                  aria-pressed={task === t}
                  onClick={() => setTask(t)}
                >
                  {tasks[t]}
                </button>
              ))}
            </div>
            {task === 'COMPARE' && selected.length < 2 && (
              <small>Select at least two documents for comparison.</small>
            )}
            <label>
              {task === 'ASK' ? (id ? 'Follow-up question' : 'Question') : 'Optional focus'}
              <textarea
                className="field"
                rows={3}
                value={question}
                onChange={(e) => setQuestion(e.target.value)}
                maxLength={800}
                disabled={waiting || !enabled}
                placeholder="Ask about your sources…"
              />
            </label>
            <div className="row spread">
              <small>
                {workspace?.enabled
                  ? workspace.model +
                    ' · ' +
                    workspace.used +
                    ' / ' +
                    workspace.limit +
                    ' requests today (UTC)'
                  : 'Document answers unavailable'}
              </small>
              {waiting ? (
                <Button className="secondary" onClick={() => abort.current?.abort()}>
                  Stop
                </Button>
              ) : (
                <Button type="submit" disabled={!canAsk}>
                  {task === 'ASK' ? 'Ask Luma' : tasks[task]}
                  <ArrowUp size={17} />
                </Button>
              )}
            </div>
          </form>
        </section>
      </div>
    </div>
  )
}
