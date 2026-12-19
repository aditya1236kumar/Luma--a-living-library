import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Routes, Route, Link } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { LibraryLayout } from './layouts/LibraryLayout'
import { ReaderProvider } from './features/reader/ReaderProvider'
import { HomePage } from './pages/HomePage'
import { CuratedPage } from './pages/CuratedPage'
import { WorkPage } from './pages/WorkPage'
import { ExplorePage, BookPage } from './pages/CatalogPages'
import { DashboardPage, LibraryPage } from './pages/ReadingPages'
import { AskPage } from './pages/WorkspacePages'
import { DocumentsPage } from './pages/DocumentsPage'
import { SessionProvider, ProtectedRoute } from './features/auth/SessionProvider'
import { consumeFragment } from './features/auth/client'
import { GuestPage, AuthPage, ProfilePage, SettingsPage } from './pages/AccountPages'
import './styles.css'

const linkToken = consumeFragment(window.location, window.history)
const queryClient = new QueryClient()
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <SessionProvider>
        <ReaderProvider>
          <BrowserRouter>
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
          </BrowserRouter>
        </ReaderProvider>
      </SessionProvider>
    </QueryClientProvider>
  </StrictMode>,
)
