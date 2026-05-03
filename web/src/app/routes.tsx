import { Routes, Route, Navigate } from 'react-router-dom'
import { useAuth } from './providers'
import { AppShell } from './AppShell'
import { RegisterScreen } from '../features/auth/RegisterScreen'
import { ReAuthScreen } from '../features/auth/ReAuthScreen'
import { LossOfAccessHelpScreen } from '../features/auth/LossOfAccessHelpScreen'
import es from '../locales/es.json'

const t = es.shell

function HomeScreen() {
  return (
    <AppShell>
      <div className="py-8">
        <p className="text-muted-foreground text-sm">{t.homeWelcome}</p>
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
      {/* Fallback */}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
