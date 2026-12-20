import { createContext, useCallback, useContext, useEffect, useRef, type ReactNode } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Navigate, Outlet } from 'react-router-dom'
import { api, clearToken, type Session } from './client'

type State = Session & {
  pending: boolean
  offline: boolean
  expired: boolean
  reload: (broadcast?: boolean) => Promise<void>
  finishSignOut: () => void
}
const Context = createContext<State | null>(null)
export function useSession() {
  const value = useContext(Context)
  if (!value) throw new Error('Missing session provider')
  return value
}

export function SessionProvider({ children }: { children: ReactNode }) {
  const client = useQueryClient()
  const channel = useRef<BroadcastChannel | null>(null)
  const session = useQuery({
    queryKey: ['session'],
    queryFn: async ({ signal }) => {
      const current = await api<Session>('/auth/session', 'GET', undefined, signal)
      const previous = client.getQueryData<Session>(['session'])
      return { ...current, expired: !!previous?.user && !current.user }
    },
    retry: false,
    refetchOnWindowFocus: 'always',
    staleTime: 0,
  })
  const user = session.isError ? null : (session.data?.user ?? null)
  const id = user?.id
  function finishSignOut() {
    // Leave the protected route before mounting an anonymous session.
    clearToken()
    client.removeQueries({ queryKey: ['private'] })
    channel.current?.postMessage('changed')
    window.location.replace('/')
  }
  const reload = useCallback(
    async (broadcast = true) => {
      clearToken()
      await client.cancelQueries({ queryKey: ['session'] })
      client.removeQueries({ queryKey: ['private'] })
      if (broadcast) channel.current?.postMessage('changed')
      await client.invalidateQueries({ queryKey: ['session'] })
    },
    [client],
  )
  const lastUser = useRef<string | undefined>(undefined)
  useEffect(() => {
    if (lastUser.current && lastUser.current !== id) {
      client.removeQueries({ queryKey: ['private', lastUser.current] })
      clearToken()
    }
    lastUser.current = id
  }, [id, client, session.isError])
  useEffect(() => {
    const check = () => {
      void reload(false)
    }
    window.addEventListener('luma-session-check', check)
    const bus =
      typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('luma-account')
    channel.current = bus
    if (bus) bus.onmessage = check
    return () => {
      window.removeEventListener('luma-session-check', check)
      bus?.close()
    }
  }, [reload])
  useEffect(() => {
    if (!id) return
    const timeout = window.setTimeout(() => void reload(false), 30 * 60 * 1000 + 2000)
    return () => window.clearTimeout(timeout)
  }, [id, reload, session.dataUpdatedAt])
  return (
    <Context.Provider
      value={{
        user,
        google: session.data?.google ?? false,
        pending: session.isPending,
        offline: session.isError,
        expired: session.data?.expired ?? false,
        reload,
        finishSignOut,
      }}
    >
      {children}
    </Context.Provider>
  )
}

export function ProtectedRoute() {
  const { pending, user, offline, reload } = useSession()
  if (pending)
    return (
      <p role="status" className="wrap page">
        Checking your session…
      </p>
    )
  if (offline)
    return (
      <div className="wrap page">
        <p role="alert">The account service is unavailable.</p>
        <button className="text-link" onClick={() => void reload(false)}>
          Retry
        </button>
      </div>
    )
  return user ? <Outlet /> : <Navigate to="/login" replace />
}
