/* eslint-disable react-refresh/only-export-components */
import { createContext, useContext, useRef, useState, useEffect, type ReactNode } from 'react'
import { refreshAccessToken, ApiError } from '../lib/http'

interface AuthState {
  userId: string | null
  accessToken: string | null
  refreshFailed: boolean
  bootstrapDone: boolean
}

interface AuthContextValue extends AuthState {
  setAuth: (userId: string, accessToken: string) => void
  clearAuth: () => void
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [userId, setUserId] = useState<string | null>(() =>
    localStorage.getItem('userId'),
  )
  const [accessToken, setAccessToken] = useState<string | null>(null)
  const [refreshFailed, setRefreshFailed] = useState(false)
  // If no userId exists on mount, bootstrap is immediately done (no refresh needed)
  const [bootstrapDone, setBootstrapDone] = useState(
    () => localStorage.getItem('userId') === null,
  )

  useEffect(() => {
    if (userId) {
      localStorage.setItem('userId', userId)
    } else {
      localStorage.removeItem('userId')
    }
  }, [userId])

  // Guard against React StrictMode's double effect invocation: refs survive the
  // simulated unmount/remount cycle, so the second run is a no-op and only one
  // network request is sent (important because token rotation revokes the old cookie).
  const bootstrapStarted = useRef(false)

  // Silent refresh bootstrap — runs once on mount when userId exists but no in-memory token.
  // bootstrapStarted guards against StrictMode's double-invoke; cancelled is intentionally
  // absent because React 18 silently drops setState calls on unmounted components.
  useEffect(() => {
    if (bootstrapStarted.current) return
    bootstrapStarted.current = true

    const storedUserId = localStorage.getItem('userId')
    if (!storedUserId) return

    refreshAccessToken()
      .then(({ accessToken: jwt }) => {
        setAccessToken(jwt)
        setBootstrapDone(true)
      })
      .catch((err: unknown) => {
        if (err instanceof ApiError && err.status === 401) {
          // UX-DR12: don't remove userId, don't send to first-visit registration
          setRefreshFailed(true)
        }
        setBootstrapDone(true)
      })
  }, [])

  function setAuth(newUserId: string, newToken: string) {
    setUserId(newUserId)
    setAccessToken(newToken)
    setRefreshFailed(false)
  }

  function clearAuth() {
    setUserId(null)
    setAccessToken(null)
    setRefreshFailed(false)
  }

  // Minimal blocking UI while the silent refresh is in flight
  if (!bootstrapDone) {
    return (
      <div className="flex items-center justify-center min-h-screen bg-background">
        <span className="text-muted-foreground text-sm">Cargando…</span>
      </div>
    )
  }

  return (
    <AuthContext.Provider value={{ userId, accessToken, refreshFailed, bootstrapDone, setAuth, clearAuth }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}
