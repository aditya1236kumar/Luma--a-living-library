import { Component, type ReactNode } from 'react'

export class RouteBoundary extends Component<{ children: ReactNode }> {
  state = { failed: false }
  static getDerivedStateFromError() {
    return { failed: true }
  }
  render() {
    return this.state.failed ? (
      <div className="wrap page" role="alert">
        <h1>This page couldn’t load</h1>
        <p>Check your connection and reload to get the latest version.</p>
        <button className="btn" onClick={() => window.location.reload()}>
          Reload page
        </button>
      </div>
    ) : (
      this.props.children
    )
  }
}
