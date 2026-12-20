import type { Row } from './library'

export function libraryScope(pathname: string) {
  // Match the router's case-insensitive paths and optional trailing slashes.
  const path = pathname.toLowerCase().replace(/\/+$/, '')
  if (!path || path === '/collection' || /^\/books\/\d+$/.test(path)) return 'editions'
  if (/^\/(explore|library|dashboard|recommendations|books)(\/|$)/.test(path)) return 'all'
  return 'none'
}

export async function loadLibrary(editionsOnly: boolean, read: (url: string) => Promise<Row[]>) {
  const rows: Row[] = []
  const seen = new Set<string>()
  let cursor: string | undefined
  for (let page = 0; ; page++) {
    const params = new URLSearchParams()
    if (editionsOnly) params.set('editionsOnly', 'true')
    if (cursor) params.set('after', cursor)
    else params.set('page', String(page))
    const slice = await read('/me/library?' + params)
    rows.push(...slice)
    if (slice.length < 100) return rows
    // Older APIs use page numbers during a rolling deployment.
    cursor = slice.at(-1)?.cursor
    if (cursor && seen.has(cursor)) throw new Error('Library pagination did not advance')
    if (cursor) seen.add(cursor)
  }
}
