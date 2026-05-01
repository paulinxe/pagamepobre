import { Routes, Route, Navigate } from 'react-router-dom'
import { useAuth } from './providers'
import { RegisterScreen } from '../features/auth/RegisterScreen'

function HomeScreen() {
  return (
    <div className="flex items-center justify-center min-h-screen">
      <h1 className="text-2xl font-bold text-foreground">Home</h1>
    </div>
  )
}

export function AppRoutes() {
  const { userId, accessToken } = useAuth()
  const isAuthenticated = userId !== null && accessToken !== null

  return (
    <Routes>
      <Route
        path="/"
        element={
          isAuthenticated ? <Navigate to="/home" replace /> : <RegisterScreen />
        }
      />
      <Route
        path="/home"
        element={
          isAuthenticated ? <HomeScreen /> : <Navigate to="/" replace />
        }
      />
      {/* Fallback */}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
