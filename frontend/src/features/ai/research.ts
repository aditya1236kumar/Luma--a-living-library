import { api, ApiError, clearToken } from '../auth/client'

export const base = '/me/research'
export const tasks = {
  ASK: 'Ask a question',
  SUMMARY: 'Summarize',
  CONCEPTS: 'Key concepts',
  COMPARE: 'Compare documents',
  STUDY: 'Study questions',
}
export type Task = keyof typeof tasks
type Source = {
  id: string
  label: string
  state: 'INDEXED' | 'INDEXING' | 'QUEUED' | 'FAILED' | 'LIMITED'
  chunks: number
  indexed: number
}
export type Workspace = {
  enabled: boolean
  model: string
  sources: Source[]
  used: number
  limit: number
}
export type Thread = { id: string; title: string; documents: string[] }
export type Citation = {
  reference: number
  chunkId: string
  documentId: string
  label: string
  page: number
  excerpt: string
  similarity: number
}
export type Message = {
  id: string
  role: 'USER' | 'ASSISTANT'
  text: string
  task: Task
  outcome: string
  model?: string
  inputTokens?: number
  outputTokens?: number
  elapsedMs?: number
  citations: Citation[]
}
export type History = { conversation: Thread; messages: Message[] }
export type Request = { task: Task; question: string; documents: string[]; conversationId?: string }

export async function readAnswer(
  stream: ReadableStream<Uint8Array>,
  append: (delta: string) => void,
) {
  const reader = stream.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  try {
    for (;;) {
      const { value, done } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })
      const lines = buffer.split('\n')
      buffer = lines.pop() ?? ''
      for (const line of lines) {
        if (!line) continue
        const event = JSON.parse(line) as { type: string; text: string; conversationId?: string }
        if (event.type === 'error') throw new ApiError(503, event.text)
        if (event.type === 'claim') append(event.text)
        if (event.type === 'done' && event.conversationId) return event.conversationId
      }
    }
  } finally {
    reader.releaseLock()
  }
  throw new ApiError(503, 'The response was interrupted. Check your conversation history.')
}

export async function ask(data: Request, append: (delta: string) => void, signal: AbortSignal) {
  const { token } = await api<{ token: string }>('/auth/csrf', 'GET', undefined, signal)
  const response = await fetch('/api/v1' + base + '/ask', {
    method: 'POST',
    credentials: 'same-origin',
    signal: AbortSignal.any([signal, AbortSignal.timeout(615000)]),
    cache: 'no-store',
    headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': token },
    body: JSON.stringify(data),
  })
  if (!response.ok || !response.body) {
    if (response.status === 401 || response.status === 403) {
      clearToken()
      window.dispatchEvent(new Event('luma-session-check'))
    }
    const problem = await response.json().catch(() => null)
    throw new ApiError(response.status, problem?.detail ?? 'Research is temporarily unavailable.')
  }
  return readAnswer(response.body, append)
}
