import { Routes, Route, Navigate } from 'react-router-dom'
import { useAuth } from './providers'
import { RegisterScreen } from '../features/auth/RegisterScreen'
import { ReAuthScreen } from '../features/auth/ReAuthScreen'
import { LossOfAccessHelpScreen } from '../features/auth/LossOfAccessHelpScreen'
import { CreateGroupPage } from '../features/groups/CreateGroupPage'
import { GroupHubPage } from '../features/groups/GroupHubPage'
import { HomePage } from '../features/groups/HomePage'
import { JoinPlaceholderPage } from '../features/groups/JoinPlaceholderPage'

// Back-compat: old flows navigate to /home; redirect to /
function HomeRedirect() {
  return <Navigate to="/" replace />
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

      {/* Join placeholder (Story 2.2) — real flow is Story 2.4 */}
      <Route
        path="/join"
        element={
          isAuthenticated ? <JoinPlaceholderPage /> : <Navigate to="/" replace />
        }
      />

      {/* Fallback */}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
