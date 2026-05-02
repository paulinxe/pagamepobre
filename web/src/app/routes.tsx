import { Routes, Route, Navigate } from 'react-router-dom'
import { useAuth } from './providers'
import { RegisterScreen } from '../features/auth/RegisterScreen'
import es from '../locales/es.json'

const t = es.auth.sessionExpired

function HomeScreen() {
  return (
    <div className="flex items-center justify-center min-h-screen">
      <h1 className="text-2xl font-bold text-foreground">Home</h1>
    </div>
  )
}

// Placeholder for Story 1.4 "Volver a entrar" re-authentication flow
function SessionExpiredScreen() {
  return (
    <div className="flex flex-col items-center justify-center min-h-screen bg-background px-6">
      <div className="w-full max-w-sm bg-card rounded-2xl p-6 shadow-sm border border-border text-center">
        <h2 className="text-xl font-bold text-foreground mb-3">{t.title}</h2>
        <p className="text-sm text-muted-foreground mb-6">{t.message}</p>
        <button
          disabled
          className="w-full h-12 text-base font-semibold rounded-lg bg-primary text-primary-foreground opacity-50 cursor-not-allowed"
        >
          {t.returnButton}
        </button>
      </div>
    </div>
  )
}

export function AppRoutes() {
  const { userId, accessToken, refreshFailed } = useAuth()
  const isAuthenticated = userId !== null && accessToken !== null

  return (
    <Routes>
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
      {/* Session dead: userId present but refresh failed — prep for Story 1.4 */}
      <Route
        path="/session-expired"
        element={
          isAuthenticated
            ? <Navigate to="/home" replace />
            : userId && refreshFailed
              ? <SessionExpiredScreen />
              : <Navigate to="/" replace />
        }
      />
      {/* Fallback */}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
