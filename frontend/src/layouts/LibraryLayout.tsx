import { RouteBoundary } from '../components/RouteBoundary'
import { Suspense, useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import {
  ChartNoAxesColumn,
  Compass,
  ChevronDown,
  CircleUserRound,
  Files,
  House,
  LibraryBig,
  LogIn,
  Menu,
  Moon,
  Search,
  Settings,
  Sparkles,
  Sun,
  UserRound,
  X,
} from 'lucide-react'
import { useSession } from '../features/auth/SessionProvider'
import { useReader } from '../features/reader/ReaderProvider'

const mainLinks = [
  ['/', 'Home', House],
  ['/explore', 'Explore', Search],
  ['/library', 'My Library', LibraryBig],
  ['/ask', 'Ask Luma', Sparkles],
  ['/documents', 'Documents', Files],
] as const
const readerLinks = [
  ['/recommendations', 'Recommendations', Compass],
  ['/dashboard', 'Reading dashboard', ChartNoAxesColumn],
  ['/profile', 'Profile', CircleUserRound],
  ['/settings', 'Settings', Settings],
  ['/login', 'Sign in', LogIn],
] as const

function Header() {
  const { user } = useSession()
  const { reader, update } = useReader()
  const [open, setOpen] = useState(false)
  const menu = useRef<HTMLDivElement>(null)
  const trigger = useRef<HTMLButtonElement>(null)
  const dark = reader.theme === 'dark'
  useEffect(() => {
    if (!open) return
    function outside(event: Event) {
      if (!menu.current?.contains(event.target as Node)) setOpen(false)
    }
    function escape(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setOpen(false)
        trigger.current?.focus()
      }
    }
    document.addEventListener('pointerdown', outside)
    document.addEventListener('focusin', outside)
    document.addEventListener('keydown', escape)
    return () => {
      document.removeEventListener('pointerdown', outside)
      document.removeEventListener('focusin', outside)
      document.removeEventListener('keydown', escape)
    }
  }, [open])
  return (
    <header className="mast">
      <div className="wrap mast-inner">
        <Link to="/" aria-label="Luma home" className="logo">
          luma<span>✦</span>
        </Link>
        <nav className="primary" aria-label="Main">
          {mainLinks.map(([href, label, Icon]) => (
            <NavLink key={href} to={href}>
              {href === '/ask' && <Icon size={16} />}
              {label}
            </NavLink>
          ))}
        </nav>
        <div className="tools row">
          <button
            className="icon"
            aria-label={'Switch to ' + (dark ? 'light' : 'dark') + ' theme'}
            onClick={() => update({ theme: dark ? 'light' : 'dark' })}
          >
            {dark ? <Sun /> : <Moon />}
          </button>
          <div className="menu" ref={menu}>
            <button
              className="reader"
              ref={trigger}
              aria-label="Navigation and reader menu"
              aria-expanded={open}
              aria-controls={open ? 'reader-links' : undefined}
              onClick={() => setOpen(!open)}
            >
              <span className="avatar">
                {reader.name ? Array.from(reader.name)[0].toUpperCase() : <UserRound size={19} />}
              </span>
              <ChevronDown size={15} className="chevron" />
              {open ? <X className="hamburger" /> : <Menu className="hamburger" />}
            </button>
            {open && (
              <nav className="dropdown" aria-label="Reader" id="reader-links">
                {[...mainLinks, ...readerLinks.filter(([href]) => !user || href !== '/login')].map(
                  ([href, label, Icon], i) => (
                    <NavLink
                      key={href}
                      to={href === '/profile' && !user ? '/guest' : href}
                      className={i < mainLinks.length ? 'mobile-link' : ''}
                      onClick={() => setOpen(false)}
                    >
                      <Icon size={18} />
                      {label}
                    </NavLink>
                  ),
                )}
              </nav>
            )}
          </div>
        </div>
      </div>
    </header>
  )
}

export function LibraryLayout() {
  const { user } = useSession()
  const { pathname } = useLocation()
  const main = useRef<HTMLElement>(null)
  const previous = useRef(pathname)
  useEffect(() => {
    if (previous.current !== pathname) {
      main.current?.focus({ preventScroll: true })
      window.scrollTo(0, 0)
      previous.current = pathname
    }
    const title = main.current?.querySelector('h1')?.textContent || 'Book details'
    document.title = pathname === '/' ? 'Luma — A Living Library' : title + ' · Luma'
  }, [pathname])
  return (
    <>
      <a href="#main" className="skip">
        Skip to content
      </a>
      <Header />
      <main ref={main} tabIndex={-1} id="main">
        <div key={pathname + (user?.id ?? 'guest')} className="route">
          <RouteBoundary>
            <Suspense
              fallback={
                <p className="wrap page" role="status">
                  Loading page…
                </p>
              }
            >
              <Outlet />
            </Suspense>
          </RouteBoundary>
        </div>
      </main>
      <footer>
        <div className="wrap row spread">
          <Link to="/" className="logo" aria-label="Luma home">
            luma<span>✦</span>
          </Link>
          <nav aria-label="Footer" className="row">
            <Link to="/dashboard">Reading dashboard</Link>
            <Link to={user ? '/profile' : '/guest'}>Profile</Link>
            <Link to="/settings">Settings</Link>
            {import.meta.env.VITE_LEGACY_URL && (
              <a href={import.meta.env.VITE_LEGACY_URL}>Original Luma ↗</a>
            )}
          </nav>
        </div>
      </footer>
    </>
  )
}
