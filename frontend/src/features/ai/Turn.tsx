import { useState } from 'react'
import { BookOpenText } from 'lucide-react'
import { Dialog } from '../../components/Primitives'
import { tasks, type Citation, type Message } from './research'

export function Turn({ message: m }: { message: Message }) {
  const [active, setActive] = useState<Citation>()
  if (m.role === 'USER')
    return (
      <article className="question-turn">
        <small>{tasks[m.task] ?? 'Question'}</small>
        <p>{m.text}</p>
      </article>
    )
  const citation = (ref: number) => m.citations.find((c) => c.reference === ref)
  const noAnswer = m.outcome === 'INSUFFICIENT' || m.outcome === 'UNVERIFIED'
  return (
    <article className="answer-turn">
      <div className="row">
        <BookOpenText size={18} />
        <strong>{noAnswer ? 'No verified answer' : 'From your documents'}</strong>
      </div>
      {noAnswer ? (
        <p>
          {m.outcome === 'INSUFFICIENT'
            ? 'The selected passages do not provide enough evidence. Try another question or include other documents.'
            : 'Luma could not verify the source references for this answer. Try a more specific question.'}
        </p>
      ) : (
        <>
          <p>
            {m.text.split(/(\[\d+\])/).map((part, index) => {
              const match = part.match(/^\[(\d+)\]$/)
              const ref = match ? citation(Number(match[1])) : undefined
              return ref ? (
                <button
                  key={index}
                  className="cite-link"
                  aria-label={
                    'Read source ' + ref.reference + ', ' + ref.label + ', page ' + ref.page
                  }
                  onClick={() => setActive(ref)}
                >
                  {part}
                </button>
              ) : (
                part
              )
            })}
          </p>
          {m.outcome === 'PARTIAL' && (
            <p>Some statements were removed because their references could not be verified.</p>
          )}
          <div className="row">
            {m.citations.map((c) => (
              <button className="source-chip" key={c.reference} onClick={() => setActive(c)}>
                [{c.reference}] {c.label} · p. {c.page}
              </button>
            ))}
          </div>
        </>
      )}
      <small className="muted">
        {m.model} · {m.elapsedMs} ms
        {m.inputTokens != null ? ' · ' + m.inputTokens + ' input tokens' : ''}
        {m.outputTokens != null ? ' · ' + m.outputTokens + ' output tokens' : ''}
      </small>
      {active && (
        <Dialog title="Source passage" onClose={() => setActive(undefined)}>
          <strong>
            {active.label} · Page {active.page}
          </strong>
          <p className="passage">{active.excerpt}</p>
          <small>The excerpt Luma received for this answer.</small>
        </Dialog>
      )}
    </article>
  )
}
