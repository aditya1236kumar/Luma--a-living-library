import { useEffect, useRef, useState, type FormEvent } from 'react'
import { UploadCloud, FileText } from 'lucide-react'
import { Button } from '../../components/Primitives'
import { messageFor } from '../auth/client'
import { upload, validateFile } from './documents'

type Props = { limit: number; onStored: () => void; folder: string }
export function UploadPanel({ limit, onStored, folder }: Props) {
  const [file, setFile] = useState<File>()
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [drag, setDrag] = useState(false)
  const [progress, setProgress] = useState<number>()
  const controller = useRef<AbortController | null>(null)
  const busy = progress !== undefined
  const picker = useRef<HTMLInputElement>(null)
  useEffect(() => () => controller.current?.abort(), [])

  function select(files: FileList | null) {
    if (busy || !files?.length) return
    const message = files.length > 1 ? 'Choose one file at a time.' : validateFile(files[0], limit)
    setError(message)
    setNotice('')
    setFile(message ? undefined : files[0])
    if (picker.current) picker.current.value = ''
  }
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!file || busy) return
    const data = new FormData(event.currentTarget)
    controller.current = new AbortController()
    setProgress(0)
    setError('')
    try {
      const saved = await upload(
        file,
        String(data.get('rights')),
        String(data.get('folder')),
        setProgress,
        controller.current.signal,
      )
      setNotice(saved.label + ' was uploaded and queued for extraction.')
      setFile(undefined)
      onStored()
    } catch (e) {
      if (!controller.current.signal.aborted) setError(messageFor(e))
    } finally {
      setProgress(undefined)
    }
  }
  return (
    <section className="upload-panel" aria-label="Upload a document">
      <input
        hidden
        type="file"
        accept=".txt,.pdf,text/plain,application/pdf"
        ref={picker}
        onChange={(e) => select(e.target.files)}
      />
      <button
        type="button"
        className="drop-area"
        data-drag={drag}
        disabled={busy}
        onClick={() => picker.current?.click()}
        onDragOver={(e) => {
          e.preventDefault()
          setDrag(true)
        }}
        onDragLeave={() => setDrag(false)}
        onDrop={(e) => {
          e.preventDefault()
          setDrag(false)
          select(e.dataTransfer.files)
        }}
      >
        {file ? <FileText size={30} /> : <UploadCloud size={31} />}
        <span>
          <strong>{file ? file.name : 'Drop a file here or browse'}</strong>
          <small>
            {file
              ? 'Choose a different file'
              : 'Text-based PDF or UTF-8 TXT · ' +
                (limit / 1048576).toLocaleString(undefined, { maximumFractionDigits: 3 }) +
                ' MiB maximum'}
          </small>
        </span>
      </button>
      {file && (
        <form className="document-form" onSubmit={submit}>
          <label>
            Permission to upload
            <select className="field" name="rights" defaultValue="" required disabled={busy}>
              <option value="" disabled>
                Select your rights
              </option>
              <option value="OWNED">I own this content</option>
              <option value="LICENSED">I have permission</option>
              <option value="PUBLIC_DOMAIN">Public domain</option>
            </select>
          </label>
          <label>
            Folder
            <input
              className="field"
              name="folder"
              list="document-folders"
              maxLength={80}
              defaultValue={folder}
              placeholder="Optional folder"
              disabled={busy}
            />
          </label>
          <div className="row">
            <Button type="submit" disabled={busy}>
              Upload
            </Button>
            <Button
              className="secondary"
              disabled={busy}
              onClick={() => {
                setFile(undefined)
                setError('')
              }}
            >
              Cancel
            </Button>
          </div>
          {busy && (
            <label className="file-progress">
              {progress === 100 ? 'Saving file…' : 'Uploading · ' + progress + '%'}
              <progress value={progress} max="100" />
            </label>
          )}
        </form>
      )}
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
    </section>
  )
}
