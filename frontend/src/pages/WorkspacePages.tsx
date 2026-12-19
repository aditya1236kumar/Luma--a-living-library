import { Link } from 'react-router-dom'
import { BookOpen, ArrowRight, ArrowUp, Files, Sparkles } from 'lucide-react'

export function AskPage() {
  return (
    <div className="wrap page narrow ask">
      <Sparkles size={38} strokeWidth={1.35} />
      <h1>
        Ask Luma <em>AI</em>
      </h1>
      <p>Questions about your books and documents will live here.</p>
      <div className="composer">
        <textarea
          disabled
          rows={3}
          aria-label="Question for Luma"
          placeholder="Ask about a passage or an idea…"
        />
        <div className="row spread">
          <span>AI answers are not available yet.</span>
          <button className="icon circle" aria-label="Send question" disabled>
            <ArrowUp />
          </button>
        </div>
      </div>
      <div className="btm-links">
        <Link to="/documents">
          <Files />
          Document workspace
          <ArrowRight />
        </Link>
        <Link to="/explore">
          <BookOpen />
          Search the book collection
          <ArrowRight />
        </Link>
      </div>
    </div>
  )
}
