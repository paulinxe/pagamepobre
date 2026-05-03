import { Routes, Route, Navigate, useNavigate } from 'react-router-dom'
import { useLocation } from 'react-router-dom'
import { useAuth } from './providers'
import { AppShell } from './AppShell'
import { Button } from '../components/ui/Button'
import { RegisterScreen } from '../features/auth/RegisterScreen'
import { ReAuthScreen } from '../features/auth/ReAuthScreen'
import { LossOfAccessHelpScreen } from '../features/auth/LossOfAccessHelpScreen'
import { CreateGroupPage } from '../features/groups/CreateGroupPage'
import { GroupHubPage } from '../features/groups/GroupHubPage'
import es from '../locales/es.json'

const t = es.shell

function HomeScreen() {
  const navigate = useNavigate()
  const location = useLocation()
  const navError = (location.state as { error: string } | null)?.error ?? null

  return (
    <AppShell>
      <div className="py-8">
        {navError && (
          <p className="text-sm text-destructive mb-4" role="alert">{navError}</p>
        )}
        <p className="text-muted-foreground text-sm mb-6">{t.homeWelcome}</p>
        <Button className="w-full" onClick={() => navigate('/groups/new')}>
          {t.homeCreateGroup}
        </Button>
      </div>
    </AppShell>
  )
}

export function AppRoutes() {
  const { userId, accessToken, refreshFailed } = useAuth()
  const isAuthenticated = userId !== null && accessToken !== null

  return (
    <Routes>
      {/* Story 1.5 — public help; no auth gate, deep-links OK */}
      <Route path="/ayuda/sin-recuperacion" element={<LossOfAccessHelpScreen />} />
      <Route
        path="/"
        element={
          isAuthenticated
            ? <Navigate to="/home" replace />
            : userId && refreshFailed
              ? <Navigate to="/session-expired" replace />
              : <RegisterScreen />
        }
      />
      <Route
        path="/home"
        element={
          isAuthenticated ? <HomeScreen /> : <Navigate to="/" replace />
        }
      />
      {/* Session dead: userId present but refresh failed → re-authentication gate (Story 1.4) */}
      <Route
        path="/session-expired"
        element={
          isAuthenticated
            ? <Navigate to="/home" replace />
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
      {/* Fallback */}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
