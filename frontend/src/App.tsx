import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { lazy, Suspense, useState } from 'react'
import {
  BrowserRouter,
  Link,
  Navigate,
  Outlet,
  Route,
  Routes,
  useLocation,
  useNavigate,
} from 'react-router-dom'
import { AuthProvider } from './auth/AuthContext'
import { useAuth } from './auth/useAuth'
import { Icon } from './components/Icon'
import { WakingUpBanner } from './components/WakingUpBanner'
import { DashboardPage } from './pages/DashboardPage'
import { LoginPage, RegisterPage } from './pages/AuthPages'
import { NotFoundPage } from './pages/NotFoundPage'
import { ApiError } from './lib/api'

const LinkDetailsPage = lazy(() =>
  import('./pages/LinkDetailsPage').then((module) => ({ default: module.LinkDetailsPage })),
)

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: (failureCount, error) => error instanceof ApiError
        ? error.status >= 500 && failureCount < 1
        : failureCount < 1,
      refetchOnWindowFocus: false,
    },
  },
})

function ProtectedLayout() {
  const { tokens, isRestoring, restoreError, retryRestore, signOut } = useAuth()
  const location = useLocation()
  const navigate = useNavigate()
  const [logoutError, setLogoutError] = useState('')

  if (isRestoring) {
    return (
      <main className="grid min-h-screen place-items-center bg-ink-950 text-paper">
        <p role="status" className="text-sm text-muted">Restoring your session...</p>
      </main>
    )
  }

  if (!tokens && restoreError) {
    return (
      <main className="grid min-h-screen place-items-center bg-ink-950 px-5 text-paper">
        <section className="w-full max-w-md rounded-2xl border border-white/[0.08] bg-ink-900 p-6">
          <p role="alert" className="mb-4 text-sm text-coral">
            We could not restore your session: {restoreError}
          </p>
          <button
            type="button"
            onClick={() => void retryRestore()}
            className="rounded-xl bg-lime px-4 py-2 text-sm font-semibold text-ink-950"
          >
            Retry
          </button>
          <Link to="/login" className="ml-4 text-sm text-muted hover:text-paper">
            Sign in
          </Link>
        </section>
      </main>
    )
  }

  if (!tokens) {
    return <Navigate to="/login" replace state={{ from: location }} />
  }

  async function handleSignOut() {
    setLogoutError('')
    try {
      await signOut()
      queryClient.clear()
      navigate('/login', { replace: true })
    } catch (error) {
      setLogoutError(error instanceof Error ? error.message : 'Could not sign out.')
    }
  }

  return (
    <div className="min-h-screen md:flex">
      <aside className="hidden w-[248px] shrink-0 border-r border-white/[0.07] bg-ink-950/75 px-5 py-6 md:flex md:flex-col">
        <Link to="/" className="mb-12 flex items-center gap-3 px-2">
          <span className="grid h-9 w-9 place-items-center rounded-xl bg-lime text-ink-950">
            <Icon name="link" size={19} />
          </span>
          <span className="font-display text-[19px] font-bold tracking-[-0.06em] text-paper">
            linkly<span className="text-lime">.</span>
          </span>
        </Link>

        <p className="mb-3 px-3 text-[10px] font-semibold uppercase tracking-[0.2em] text-muted/70">
          Workspace
        </p>
        <Link
          to="/"
          className="flex items-center gap-3 rounded-xl bg-white/[0.06] px-3 py-3 text-sm font-medium text-paper shadow-[inset_2px_0_0_#c9f36a]"
        >
          <Icon name="grid" className="text-lime" />
          Overview
        </Link>

        <div className="mt-auto">
          <div className="mb-5 rounded-2xl border border-white/[0.07] bg-ink-900 p-4">
            <div className="mb-3 flex items-center gap-2 text-xs font-medium text-muted">
              <span className="h-1.5 w-1.5 rounded-full bg-lime shadow-[0_0_10px_#c9f36a]" />
              System operational
            </div>
            <p className="text-[11px] leading-relaxed text-muted/70">
              Your links are ready to travel. Analytics update as clicks come in.
            </p>
          </div>
          <button
            type="button"
            onClick={() => void handleSignOut()}
            className="flex w-full items-center gap-3 rounded-xl px-3 py-3 text-sm text-muted transition hover:bg-white/[0.05] hover:text-paper"
          >
            <Icon name="logout" />
            Sign out
          </button>
          {logoutError && (
            <p role="alert" className="px-3 pt-2 text-xs text-coral">
              {logoutError}
            </p>
          )}
        </div>
      </aside>

      <div className="min-w-0 flex-1">
        <header className="sticky top-0 z-30 flex h-[68px] items-center justify-between border-b border-white/[0.07] bg-ink-950/85 px-5 backdrop-blur-xl sm:px-8 md:px-10">
          <Link to="/" className="flex items-center gap-2 md:hidden">
            <span className="grid h-8 w-8 place-items-center rounded-lg bg-lime text-ink-950">
              <Icon name="link" size={17} />
            </span>
            <span className="font-bold tracking-[-0.06em]">linkly<span className="text-lime">.</span></span>
          </Link>
          <div className="hidden items-center gap-2 text-xs text-muted md:flex">
            <span className="h-1.5 w-1.5 rounded-full bg-lime" />
            Personal workspace
            <span className="px-1 text-white/20">/</span>
            <span className="text-paper/70">Link intelligence</span>
          </div>
          <div className="ml-auto flex items-center gap-3">
            <span className="hidden text-xs text-muted sm:inline">Built for better links</span>
            <span className="grid h-8 w-8 place-items-center rounded-full border border-lime/20 bg-lime/10 text-xs font-semibold text-lime">
              L
            </span>
          </div>
        </header>
        <main className="mx-auto w-full max-w-[1440px] px-5 pb-28 pt-8 sm:px-8 md:px-10 md:pb-12 md:pt-10">
          <Outlet />
        </main>
      </div>

      <nav className="fixed inset-x-0 bottom-0 z-40 flex border-t border-white/[0.08] bg-ink-950/95 px-6 py-3 backdrop-blur-xl md:hidden">
        <Link to="/" className="mx-auto flex flex-col items-center gap-1 text-lime">
          <Icon name="grid" />
          <span className="text-[10px] font-medium">Overview</span>
        </Link>
        <button
          type="button"
          onClick={() => void handleSignOut()}
          className="mx-auto flex flex-col items-center gap-1 text-muted"
        >
          <Icon name="logout" />
          <span className="text-[10px] font-medium">Sign out</span>
        </button>
      </nav>
    </div>
  )
}

export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AuthProvider>
          <Suspense fallback={<div className="min-h-screen animate-pulse bg-ink-950" aria-label="Loading page" />}>
            <Routes>
              <Route path="/login" element={<LoginPage />} />
              <Route path="/register" element={<RegisterPage />} />
              <Route element={<ProtectedLayout />}>
                <Route path="/" element={<DashboardPage />} />
                <Route path="/links/:code" element={<LinkDetailsPage />} />
              </Route>
              <Route path="*" element={<NotFoundPage />} />
            </Routes>
          </Suspense>
          <WakingUpBanner />
        </AuthProvider>
      </BrowserRouter>
    </QueryClientProvider>
  )
}
