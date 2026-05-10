import { type ReactNode } from 'react'
import { Routes, Route, Navigate, useLocation } from 'react-router-dom'
import { useAuth } from './providers'
import { RegisterScreen } from '../features/auth/RegisterScreen'
import { ReAuthScreen } from '../features/auth/ReAuthScreen'
import { LossOfAccessHelpScreen } from '../features/auth/LossOfAccessHelpScreen'
import { CreateGroupPage } from '../features/groups/CreateGroupPage'
import { GroupHubPage } from '../features/groups/GroupHubPage'
import { HomePage } from '../features/groups/HomePage'
import { JoinEntryPage } from '../features/groups/JoinEntryPage'
import { JoinPage } from '../features/groups/JoinPage'
import { MemberRosterPage } from '../features/groups/MemberRosterPage'
import { BalancesPage } from '../features/groups/BalancesPage'
import { PendingListPage } from '../features/groups/PendingListPage'

// Back-compat: old flows navigate to /home; redirect to /
function HomeRedirect() {
  return <Navigate to="/" replace />
}

// Saves the current path to sessionStorage before redirecting unauthenticated users to /.
// After successful auth, RegisterScreen/ReAuthScreen read and restore returnTo.
function RequireAuth({ children }: { children: ReactNode }) {
  const { userId, accessToken } = useAuth()
  const location = useLocation()

  if (userId === null || accessToken === null) {
    sessionStorage.setItem('returnTo', location.pathname + location.search)
    return <Navigate to="/" replace />
  }

  return <>{children}</>
}

export function AppRoutes() {
  const { userId, accessToken, refreshFailed } = useAuth()
  const isAuthenticated = userId !== null && accessToken !== null

  return (
    <Routes>
      {/* Story 1.5 — public help; no auth gate, deep-links OK */}
      <Route path="/ayuda/sin-recuperacion" element={<LossOfAccessHelpScreen />} />

      {/* Home — authenticated users see groups; unauthenticated see registration */}
      <Route
        path="/"
        element={
          isAuthenticated
            ? <HomePage />
            : userId && refreshFailed
              ? <Navigate to="/session-expired" replace />
              : <RegisterScreen />
        }
      />

      {/* Back-compat redirect for flows that still navigate to /home */}
      <Route path="/home" element={<HomeRedirect />} />

      {/* Session dead: userId present but refresh failed → re-authentication gate (Story 1.4) */}
      <Route
        path="/session-expired"
        element={
          isAuthenticated
            ? <Navigate to="/" replace />
            : userId && refreshFailed
              ? <ReAuthScreen />
              : <Navigate to="/" replace />
        }
      />

      {/* Groups — create form (Story 2.1) */}
      <Route
        path="/groups/new"
        element={
          isAuthenticated ? <CreateGroupPage /> : <Navigate to="/" replace />
        }
      />

      {/* Groups — hub (Story 2.1) */}
      <Route
        path="/groups/:id"
        element={
          isAuthenticated ? <GroupHubPage /> : <Navigate to="/" replace />
        }
      />

      {/* Join — entry page with paste field (Story 2.4) */}
      <Route
        path="/join"
        element={
          isAuthenticated ? <JoinEntryPage /> : <Navigate to="/" replace />
        }
      />

      {/* Join — deep-link token page (Story 2.4); saves returnTo for unauthenticated deep links */}
      <Route
        path="/join/:token"
        element={
          <RequireAuth>
            <JoinPage />
          </RequireAuth>
        }
      />

      {/* Groups — pending members list (Story 2.5) */}
      <Route
        path="/groups/:id/pending"
        element={
          isAuthenticated ? <PendingListPage /> : <Navigate to="/" replace />
        }
      />

      {/* Groups — member roster (Story 2.6) */}
      <Route
        path="/groups/:id/members"
        element={
          isAuthenticated ? <MemberRosterPage /> : <Navigate to="/" replace />
        }
      />

      {/* Groups — balances view (Story 4.1) */}
      <Route
        path="/groups/:id/balances"
        element={
          isAuthenticated ? <BalancesPage /> : <Navigate to="/" replace />
        }
      />

      {/* Fallback */}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
