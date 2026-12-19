import { Link, Navigate, useNavigate, useSearchParams } from 'react-router-dom'
import { useState, type FormEvent } from 'react'
import { ArrowRight, BookOpen, Check, Moon, Sun } from 'lucide-react'
import { Button, Heading, Dialog } from '../components/Primitives'
import { useReader } from '../features/reader/ReaderProvider'
import { LibraryStatus } from '../features/status/LibraryStatus'
import { useSession } from '../features/auth/SessionProvider'
import { api, messageFor } from '../features/auth/client'

const titles = {
  login: ['Welcome back', 'Sign in'],
  register: ['Create an account', 'Send verification link'],
  verify: ['Finish registration', 'Verify and create account'],
  forgot: ['Forgot your password?', 'Send reset link'],
  reset: ['Choose a password', 'Reset password'],
  delete: ['Delete your account?', 'Permanently delete account'],
}
type Mode = keyof typeof titles

export function AuthPage({ mode, token }: { mode: Mode; token?: string | null }) {
  const { user, google, reload, expired, offline, pending } = useSession()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState('')
  const isLogin = mode === 'login'
  const needsLink = ['verify', 'reset', 'delete'].includes(mode)
  const linkMissing = needsLink && !token
  const [title, label] = titles[mode]
  if (user && (isLogin || mode === 'register') && !busy) return <Navigate replace to="/profile" />
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (busy) return
    const values = Object.fromEntries(new FormData(e.currentTarget))
    setBusy(true)
    setError('')
    try {
      if (mode === 'delete') {
        await api('/me', 'DELETE', { token })
        await reload()
        navigate('/', { replace: true })
      } else {
        await api('/auth/' + mode, 'POST', needsLink ? { ...values, token } : values)
        if (isLogin) {
          await reload()
          navigate('/profile', { replace: true })
        } else if (mode === 'register' || mode === 'forgot') {
          setNotice(
            mode === 'register'
              ? 'If this address is available, a verification link will arrive by email. Open it within 15 minutes to choose your password.'
              : 'If this address has a password account, a reset link will arrive by email. It expires in 15 minutes.',
          )
        } else {
          if (mode === 'reset') await reload()
          setNotice(
            mode === 'reset'
              ? 'Your password has changed. Sign in again.'
              : 'Your email is verified. You can sign in now.',
          )
        }
      }
    } catch (error) {
      setError(messageFor(error))
    } finally {
      setBusy(false)
    }
  }
  return (
    <div className="wrap page auth">
      <div className="auth-art" aria-hidden="true" />
      <div className="auth-form">
        <BookOpen size={32} />
        <h1>{title}</h1>
        {isLogin && params.has('google') ? (
          <p role="alert" className="notice">
            Google sign-in failed. If you registered with a password, sign in with that password.
          </p>
        ) : (
          isLogin &&
          expired && (
            <p className="notice" role="status">
              Your session ended. Sign in again to access your account.
            </p>
          )
        )}
        {offline && (
          <p role="alert" className="notice">
            Account service unavailable.{' '}
            <button className="text-link" onClick={() => void reload(false)}>
              Retry
            </button>
          </p>
        )}
        {notice ? (
          <p role="status" className="notice">
            {notice}
          </p>
        ) : linkMissing ? (
          <p role="alert">Open a valid link from your email or request a new one.</p>
        ) : mode === 'delete' && !user ? (
          <p>
            {pending
              ? 'Checking session…'
              : 'Sign in, then reopen the deletion link in this browser.'}
          </p>
        ) : (
          <form onSubmit={submit}>
            {mode === 'register' && (
              <p>Verify your email first. Then choose your display name and password.</p>
            )}
            {mode === 'delete' && (
              <p>
                Deleting {user?.email} permanently removes your library, notes, history,
                conversations and document records. This cannot be undone.
              </p>
            )}
            {!needsLink && (
              <label>
                Email address
                <input
                  required
                  name="email"
                  autoComplete="email"
                  type="email"
                  maxLength={254}
                  className="field"
                  placeholder="reader@example.com"
                />
              </label>
            )}
            {mode === 'verify' && (
              <label>
                Display name
                <input
                  name="displayName"
                  autoComplete="nickname"
                  required
                  maxLength={100}
                  className="field"
                />
              </label>
            )}
            {(mode === 'reset' || mode === 'verify' || isLogin) && (
              <label>
                {isLogin ? 'Password' : 'New password'}
                <input
                  name="password"
                  required
                  type="password"
                  autoComplete={isLogin ? 'current-password' : 'new-password'}
                  minLength={isLogin ? 1 : 15}
                  maxLength={128}
                  className="field"
                />
                {!isLogin && <small>Use 15 to 128 characters.</small>}
              </label>
            )}
            {error && (
              <p role="alert" className="notice">
                {error}
              </p>
            )}
            <Button type="submit" disabled={busy || pending || offline}>
              {busy ? 'Please wait…' : label}
            </Button>
          </form>
        )}
        {isLogin && (
          <Link className="text-link" to="/forgot-password">
            Forgot password?
          </Link>
        )}
        {google && (isLogin || mode === 'register') && (
          <a className="btn secondary" href="/api/oauth2/authorization/google">
            Continue with Google
          </a>
        )}
        {isLogin ? (
          <Link className="text-link" to="/register">
            Create an account <ArrowRight size={16} />
          </Link>
        ) : (
          <Link className="text-link" to={user ? '/profile' : '/login'}>
            {user ? 'Return to profile' : 'Sign in'}
          </Link>
        )}
        {mode === 'verify' && !notice && (
          <Link className="text-link" to="/register">
            Request another link
          </Link>
        )}
        {mode === 'reset' && !notice && (
          <Link className="text-link" to="/forgot-password">
            Request another link
          </Link>
        )}
        {!user && (
          <Link className="text-link" to="/explore">
            Continue as a guest
          </Link>
        )}
      </div>
    </div>
  )
}

export function ProfilePage() {
  const { user, reload } = useSession()
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const [confirm, setConfirm] = useState(false)
  const navigate = useNavigate()
  if (!user) return null
  async function change(action: 'logout' | 'rename' | 'delete', displayName?: string) {
    setError('')
    setMessage('')
    setBusy(true)
    try {
      if (action === 'logout') {
        await api('/auth/logout', 'POST')
        await reload()
        navigate('/', { replace: true })
      } else if (action === 'rename') {
        await api('/me', 'PATCH', { displayName })
        await reload()
        setMessage('Display name saved.')
      } else {
        await api('/me/deletion-link', 'POST')
        setMessage('Check your inbox and open the deletion link within 15 minutes while signed in.')
      }
    } catch (error) {
      setError(messageFor(error))
    } finally {
      setBusy(false)
      setConfirm(false)
    }
  }
  return (
    <div className="wrap page narrow">
      <Heading title="Profile" description="Manage your account and sign-in." />
      <div className="profile row">
        <span className="monogram" aria-hidden="true">
          {Array.from(user.displayName)[0].toUpperCase()}
        </span>
        <div>
          <h2>{user.displayName}</h2>
          <p>{user.email}</p>
        </div>
        <Button className="secondary" disabled={busy} onClick={() => void change('logout')}>
          Sign out
        </Button>
      </div>
      <form
        className="account-edit"
        key={user.id}
        onSubmit={(e) => {
          e.preventDefault()
          void change('rename', String(new FormData(e.currentTarget).get('displayName')).trim())
        }}
      >
        <label>
          Display name
          <input
            className="field"
            name="displayName"
            maxLength={100}
            required
            defaultValue={user.displayName}
            autoComplete="nickname"
          />
        </label>
        <Button type="submit" disabled={busy}>
          Save changes
        </Button>
      </form>
      {message && (
        <p className="notice" role="status">
          {message}
        </p>
      )}
      {error && (
        <p className="notice" role="alert">
          {error}
        </p>
      )}
      <nav aria-label="Account links" className="profile-list">
        <Link to="/library">
          My library <ArrowRight />
        </Link>
        <Link to="/settings">
          Settings <ArrowRight />
        </Link>
        <Link to="/forgot-password">
          Reset password by email <ArrowRight />
        </Link>
      </nav>
      <button className="text-link danger" onClick={() => setConfirm(true)}>
        Delete account
      </button>
      {confirm && (
        <Dialog title="Request account deletion?" onClose={() => setConfirm(false)}>
          <p>
            We’ll email a confirmation link. Your account stays active until you confirm deletion.
          </p>
          <Button disabled={busy} onClick={() => void change('delete')}>
            Send deletion link
          </Button>
        </Dialog>
      )}
    </div>
  )
}

export function GuestPage() {
  const { user } = useSession()
  const { reader, update } = useReader()
  const [edit, setEdit] = useState(false)
  if (user) return <Navigate to="/profile" replace />
  return (
    <div className="wrap page narrow">
      <Heading title="Profile" description="Personalize your reading space on this browser." />
      <div className="profile row">
        <span className="monogram" aria-hidden="true">
          {Array.from(reader.name || 'Guest')[0].toUpperCase()}
        </span>
        <div>
          <h2>{reader.name || 'Guest reader'}</h2>
          <p>Local profile · No account connected</p>
        </div>
        <Button className="secondary" onClick={() => setEdit(true)}>
          Edit name
        </Button>
      </div>
      <nav aria-label="Profile links" className="profile-list">
        <Link to="/library">
          My library <ArrowRight />
        </Link>
        <Link to="/dashboard">
          Reading dashboard <ArrowRight />
        </Link>
        <Link to="/settings">
          Settings <ArrowRight />
        </Link>
        <Link to="/login">
          Sign in <ArrowRight />
        </Link>
      </nav>
      {edit && (
        <Dialog title="Edit display name" onClose={() => setEdit(false)}>
          <form
            onSubmit={(e) => {
              e.preventDefault()
              update(
                { name: String(new FormData(e.currentTarget).get('name') ?? '').trim() },
                'Profile updated',
              )
              setEdit(false)
            }}
          >
            <label>
              Display name
              <input
                className="field"
                name="name"
                maxLength={40}
                defaultValue={reader.name}
                placeholder="Guest reader"
              />
            </label>
            <Button type="submit">Save name</Button>
          </form>
        </Dialog>
      )}
    </div>
  )
}

export function SettingsPage() {
  const { user } = useSession()
  const { reader, update } = useReader()
  return (
    <div className="wrap page narrow">
      <Heading title="Settings" description="These preferences apply to this browser." />
      <div className="setting">
        <h2>Appearance</h2>
        <div className="row">
          {(['light', 'dark'] as const).map((mode) => (
            <Button
              className="secondary"
              key={mode}
              aria-pressed={mode === reader.theme}
              onClick={() => update({ theme: mode })}
            >
              {mode === 'light' ? (
                <>
                  <Sun size={18} />
                  Light
                </>
              ) : (
                <>
                  <Moon size={18} />
                  Dark
                </>
              )}
              {reader.theme === mode && <Check size={16} />}
            </Button>
          ))}
        </div>
      </div>
      <label className="setting">
        <span>
          Reduce motion
          <small>
            Turn off transitions. Your system’s reduced motion preference always takes priority.
          </small>
        </span>
        <input
          type="checkbox"
          checked={reader.reducedMotion}
          onChange={(e) => update({ reducedMotion: e.target.checked })}
        />
      </label>
      <div className="setting">
        <h2>Account</h2>
        <div>
          <p>
            {user
              ? 'Your library is saved to your account. Appearance stays on this device.'
              : 'Guest shelves and progress stay in this browser.'}
          </p>
          <Link className="text-link" to={user ? '/profile' : '/login'}>
            {user ? 'Manage profile' : 'Sign in'}
          </Link>
        </div>
      </div>
      <LibraryStatus />
    </div>
  )
}
