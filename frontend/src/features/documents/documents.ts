import { api, ApiError, clearToken } from '../auth/client'

export const base = '/me/documents'
export type DocumentRow = {
  id: string
  label: string
  format: 'PDF' | 'TXT' | null
  bytes: number
  folder: string
  status: 'UPLOADING' | 'PENDING' | 'PROCESSING' | 'READY' | 'FAILED' | 'OCR_REQUIRED'
  failure?: string
  retryable: boolean
  version: number
  pages?: number
  chunks: number
  createdAt: string
}
export type Listing = { items: DocumentRow[]; folders: string[]; maxBytes: number; more: boolean }
export type Passage = { documentId: string; index: number; page: number; content: string }

export function validateFile(file: Pick<File, 'name' | 'size'>, limit: number) {
  if (!/^.+\.(pdf|txt)$/i.test(file.name) || file.name.length > 255 || /[\\/]/.test(file.name))
    return 'Choose a PDF or TXT file with a plain filename.'
  if (!file.size) return 'This file is empty.'
  if (file.size > limit) return 'The file exceeds the upload limit.'
  return ''
}

export const statuses = {
  UPLOADING: 'Uploading',
  PENDING: 'Queued',
  PROCESSING: 'Extracting text',
  READY: 'Ready',
  FAILED: 'Failed',
  OCR_REQUIRED: 'OCR required',
}
export function explanation(row: Pick<DocumentRow, 'status' | 'failure'>) {
  if (row.status === 'OCR_REQUIRED')
    return 'No selectable text was found. Run OCR to make this PDF searchable, then upload the new copy.'
  if (row.status === 'PENDING' && row.failure)
    return 'Processing was interrupted. Luma will try again automatically.'
  if (row.status !== 'FAILED') return ''
  const messages: Record<string, string> = {
    PASSWORD_PROTECTED:
      'This PDF is encrypted. Upload an unlocked copy you have permission to use.',
    CORRUPT_PDF: 'This PDF could not be read. Export a fresh PDF and try again.',
    TEXT_LIMIT: 'Too much extracted text. Split the document into smaller files.',
    PAGE_LIMIT: 'This PDF exceeds 500 pages. Split it into smaller files.',
    PDF_TIMEOUT: 'Extraction timed out. Try a smaller or simpler PDF.',
    CHECKSUM_MISMATCH: 'The stored file did not match the upload. Delete it and upload a new copy.',
    NO_TEXT: 'No readable text was found.',
  }
  return messages[row.failure ?? ''] ?? 'Processing was interrupted. Please try again.'
}

export async function upload(
  file: File,
  rights: string,
  folder: string,
  progress: (value: number) => void,
  signal: AbortSignal,
) {
  const { token } = await api<{ token: string }>('/auth/csrf', 'GET', undefined, signal)
  const form = new FormData()
  form.append('file', file)
  form.append('rights', rights)
  form.append('folder', folder.trim())
  return new Promise<DocumentRow>((resolve, reject) => {
    signal.throwIfAborted()
    const xhr = new XMLHttpRequest()
    xhr.open('POST', '/api/v1' + base)
    xhr.setRequestHeader('X-CSRF-TOKEN', token)
    xhr.responseType = 'json'
    xhr.timeout = 120000
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable) progress(Math.floor((100 * e.loaded) / e.total))
    }
    const abort = () => xhr.abort()
    signal.addEventListener('abort', abort, { once: true })
    xhr.onloadend = () => signal.removeEventListener('abort', abort)
    xhr.onabort = () => reject(new DOMException('Cancelled', 'AbortError'))
    xhr.ontimeout = xhr.onerror = () =>
      reject(new ApiError(503, 'Connection interrupted. Check your documents before retrying.'))
    xhr.onload = () => {
      if (xhr.status === 202 && xhr.response?.id) {
        resolve(xhr.response)
        return
      }
      if (xhr.status === 401 || xhr.status === 403) {
        clearToken()
        window.dispatchEvent(new Event('luma-session-check'))
      }
      reject(
        new ApiError(
          xhr.status,
          xhr.status === 413
            ? 'The file exceeds the upload limit.'
            : xhr.response?.detail || 'Upload failed. Try again.',
        ),
      )
    }
    xhr.send(form)
  })
}
