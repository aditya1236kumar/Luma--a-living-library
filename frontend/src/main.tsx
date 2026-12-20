import { StrictMode, lazy } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Routes, Route, Link } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { LibraryLayout } from './layouts/LibraryLayout'
import { ReaderProvider } from './features/reader/ReaderProvider'
import { HomePage } from './pages/HomePage'
import { SessionProvider, ProtectedRoute } from './features/auth/SessionProvider'
import { consumeFragment } from './features/auth/client'
import './styles.css'

const CuratedPage = lazy(() =>
  import('./pages/CuratedPage').then((m) => ({ default: m.CuratedPage })),
)
const WorkPage = lazy(() => import('./pages/WorkPage').then((m) => ({ default: m.WorkPage })))
const ExplorePage = lazy(() =>
  import('./pages/CatalogPages').then((m) => ({ default: m.ExplorePage })),
)
const BookPage = lazy(() => import('./pages/CatalogPages').then((m) => ({ default: m.BookPage })))
const DashboardPage = lazy(() =>
  import('./pages/ReadingPages').then((m) => ({ default: m.DashboardPage })),
)
const LibraryPage = lazy(() =>
  import('./pages/ReadingPages').then((m) => ({ default: m.LibraryPage })),
)
const AskPage = lazy(() => import('./pages/WorkspacePages').then((m) => ({ default: m.AskPage })))
const DocumentsPage = lazy(() =>
  import('./pages/DocumentsPage').then((m) => ({ default: m.DocumentsPage })),
)
const RecommendationsPage = lazy(() =>
  import('./pages/RecommendationsPage').then((m) => ({ default: m.RecommendationsPage })),
)
const GuestPage = lazy(() => import('./pages/AccountPages').then((m) => ({ default: m.GuestPage })))
const AuthPage = lazy(() => import('./pages/AccountPages').then((m) => ({ default: m.AuthPage })))
const ProfilePage = lazy(() =>
  import('./pages/AccountPages').then((m) => ({ default: m.ProfilePage })),
)
const SettingsPage = lazy(() =>
  import('./pages/AccountPages').then((m) => ({ default: m.SettingsPage })),
)

const linkToken = consumeFragment(window.location, window.history)
const queryClient = new QueryClient()
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <SessionProvider>
        <BrowserRouter>
          <ReaderProvider>
            <Routes>
              <Route element={<LibraryLayout />}>
                <Route index element={<HomePage />} />
                <Route path="collection" element={<CuratedPage />} />
                <Route path="explore" element={<ExplorePage />} />
                <Route path="books/openlibrary/:id" element={<WorkPage />} />
                <Route path="books/:isbn" element={<BookPage />} />
                <Route path="library" element={<LibraryPage />} />
                <Route path="dashboard" element={<DashboardPage />} />

                <Route path="login" element={<AuthPage mode="login" />} />
                <Route path="register" element={<AuthPage mode="register" />} />
                <Route path="forgot-password" element={<AuthPage mode="forgot" />} />
                <Route
                  path="reset-password"
                  element={<AuthPage mode="reset" token={linkToken} />}
                />
                <Route path="verify" element={<AuthPage mode="verify" token={linkToken} />} />
                <Route
                  path="delete-account"
                  element={<AuthPage mode="delete" token={linkToken} />}
                />
                <Route path="guest" element={<GuestPage />} />
                <Route element={<ProtectedRoute />}>
                  <Route path="recommendations" element={<RecommendationsPage />} />
                  <Route path="ask" element={<AskPage />} />
                  <Route path="documents" element={<DocumentsPage />} />
                  <Route path="profile" element={<ProfilePage />} />
                </Route>
                <Route path="settings" element={<SettingsPage />} />
                <Route
                  path="*"
                  element={
                    <div className="wrap page">
                      <h1>Page not found</h1>
                      <Link className="text-link" to="/">
                        Return home
                      </Link>
                    </div>
                  }
                />
              </Route>
            </Routes>
          </ReaderProvider>
        </BrowserRouter>
      </SessionProvider>
    </QueryClientProvider>
  </StrictMode>,
)
