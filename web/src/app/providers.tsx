import { createContext, useContext, useState, useEffect, type ReactNode } from 'react'

interface AuthState {
  userId: string | null
  accessToken: string | null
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

  // Keep userId in localStorage in sync with state
  useEffect(() => {
    if (userId) {
      localStorage.setItem('userId', userId)
    } else {
      localStorage.removeItem('userId')
    }
  }, [userId])

  function setAuth(newUserId: string, newAccessToken: string) {
    setUserId(newUserId)
    setAccessToken(newAccessToken)
  }

  function clearAuth() {
    setUserId(null)
    setAccessToken(null)
  }

  return (
    <AuthContext.Provider value={{ userId, accessToken, setAuth, clearAuth }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}
