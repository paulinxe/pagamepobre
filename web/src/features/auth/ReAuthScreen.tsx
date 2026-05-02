import { useState, useEffect } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuth } from '../../app/providers'
import { reauthenticate, ApiError } from './api'
import { getSpanishErrorMessage } from '../../lib/errors'
import es from '../../locales/es.json'

const t = es.auth.returningUser

const PASSWORD_MIN_LENGTH = 8
const PASSWORD_MAX_LENGTH = 64

/**
 * Returning-user re-authentication screen (UX-DR12).
 * Shown when userId is in localStorage but the refresh token is dead.
 * Visually and contextually distinct from RegisterScreen ("Crear tu contraseña").
 */
export function ReAuthScreen() {
  const { userId, setAuth } = useAuth()
  const navigate = useNavigate()

  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  // Clear password from memory on unmount (AC #6)
  useEffect(() => {
    return () => setPassword('')
  }, [])

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setError(null)

    if (password.length < PASSWORD_MIN_LENGTH) {
      setError(t.errorPasswordTooShort)
      return
    }
    if (password.length > PASSWORD_MAX_LENGTH) {
      setError(t.errorPasswordTooLong)
      return
    }

    setLoading(true)
    try {
      const { userId: returnedUserId, accessToken } = await reauthenticate(userId!, password)
      setPassword('') // AC #6: clear before state update
      setAuth(returnedUserId, accessToken)
      navigate('/home', { replace: true })
    } catch (err) {
      if (err instanceof ApiError) {
        setError(getSpanishErrorMessage(err.code))
      } else {
        setError(t.errorGeneric)
      }
    } finally {
      setLoading(false)
    }
  }

  const inputClass =
    'w-full px-4 py-3 rounded-lg border border-input bg-background text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-2 focus:ring-[oklch(0.35_0.12_265/0.5)] disabled:opacity-50'

  return (
    <div className="flex flex-col items-center justify-center min-h-screen bg-gradient-to-br from-background via-background to-[oklch(0.65_0.15_185/0.05)] px-6 py-12">
      {/* App header */}
      <div className="absolute top-0 left-0 right-0 p-6 text-center">
        <h1 className="text-2xl font-bold text-foreground">pagamepobre</h1>
        <p className="text-sm text-muted-foreground mt-1">Gastos justos entre amigos</p>
      </div>

      <div className="flex flex-col items-center justify-center flex-1 w-full max-w-sm">
        <div className="w-full bg-card rounded-2xl p-6 shadow-sm border border-border">
          <h2 className="text-xl font-bold text-foreground mb-2">{t.title}</h2>
          <p className="text-sm text-muted-foreground mb-6">{t.subtitle}</p>

          <form onSubmit={handleSubmit} className="space-y-4" noValidate>
            <div>
              <label htmlFor="password" className="block text-sm font-medium text-foreground mb-2">
                {t.passwordLabel}
              </label>
              <input
                id="password"
                type="password"
                autoComplete="current-password"
                maxLength={PASSWORD_MAX_LENGTH}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                disabled={loading}
                className={inputClass}
                placeholder="••••••••"
              />
              <p className="text-xs text-muted-foreground mt-1">{t.passwordHint}</p>
            </div>

            {/* Error region (AC #4) */}
            {error && (
              <p role="alert" className="text-sm text-destructive">
                {error}
              </p>
            )}

            <button
              type="submit"
              disabled={loading}
              className="w-full h-14 text-base font-semibold rounded-lg bg-primary text-primary-foreground hover:bg-[oklch(0.4_0.12_265)] transition-all active:scale-95 disabled:opacity-60 disabled:cursor-not-allowed"
            >
              {loading ? t.loading : t.submitButton}
            </button>
          </form>
        </div>
      </div>
    </div>
  )
}
