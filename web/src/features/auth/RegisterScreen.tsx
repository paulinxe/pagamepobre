import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../../app/providers'
import { register, ApiError } from './api'
import { resolveApiErrorMessage } from '../../lib/errors'
import es from '../../locales/es.json'

const t = es.auth.firstVisit
const help = es.auth.help

const PASSWORD_MIN_LENGTH = 8
const PASSWORD_MAX_LENGTH = 64

/**
 * First-visit registration screen.
 * UX-DR12: visually distinct from returning-user flow (Story 1.4 "Volver a entrar").
 */
export function RegisterScreen() {
  const { setAuth } = useAuth()
  const navigate = useNavigate()

  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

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
    if (password !== confirm) {
      setError(t.errorPasswordMismatch)
      return
    }

    setLoading(true)
    try {
      const { userId, accessToken } = await register(password)
      setAuth(userId, accessToken)
      navigate('/home', { replace: true })
    } catch (err) {
      if (err instanceof ApiError) {
        setError(resolveApiErrorMessage(err))
      } else {
        setError(t.errorGeneric)
      }
      // UX-DR25: password field value preserved so user can retry
    } finally {
      setLoading(false)
    }
  }

  const inputClass =
    'w-full px-4 py-3 rounded-lg border border-input bg-background text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-2 focus:ring-[oklch(0.35_0.12_265/0.5)] disabled:opacity-50'

  return (
    <div className="flex flex-col items-center justify-center min-h-screen bg-gradient-to-br from-background via-background to-[oklch(0.35_0.12_265/0.05)] px-6 py-12">
      {/* App header */}
      <div className="text-center">
        <h1 className="text-2xl font-bold text-foreground">pagamepobre</h1>
        <p className="text-sm text-muted-foreground mt-1">Gastos justos entre amigos</p>
      </div>

      <div className="flex flex-col items-center justify-center flex-1 w-full max-w-sm">
        <div className="w-full bg-card rounded-2xl p-6 shadow-sm border border-border">
          <h2 className="text-xl font-bold text-foreground mb-2">{t.title}</h2>
          <p className="text-sm text-muted-foreground mb-6">
            Sin correo, sin nombre. Solo una contraseña para proteger tus datos.
          </p>

          <form onSubmit={handleSubmit} className="space-y-4" noValidate>
            <div>
              <label htmlFor="password" className="block text-sm font-medium text-foreground mb-2">
                {t.passwordLabel}
              </label>
              <input
                id="password"
                type="password"
                autoComplete="new-password"
                maxLength={PASSWORD_MAX_LENGTH}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                disabled={loading}
                className={inputClass}
                placeholder="••••••••"
              />
              <p className="text-xs text-muted-foreground mt-1">{t.passwordHint}</p>
            </div>

            <div>
              <label htmlFor="confirm-password" className="block text-sm font-medium text-foreground mb-2">
                {t.confirmPasswordLabel}
              </label>
              <input
                id="confirm-password"
                type="password"
                autoComplete="new-password"
                maxLength={PASSWORD_MAX_LENGTH}
                value={confirm}
                onChange={(e) => setConfirm(e.target.value)}
                disabled={loading}
                className={inputClass}
                placeholder="••••••••"
              />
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

            <p className="text-center pt-2">
              <Link
                to="/ayuda/sin-recuperacion"
                className="text-sm text-muted-foreground underline-offset-4 hover:text-foreground hover:underline focus:outline-none focus-visible:ring-2 focus-visible:ring-ring rounded-sm"
              >
                {help.linkText}
              </Link>
            </p>
          </form>
        </div>

        <p className="text-xs text-muted-foreground text-center mt-6 px-4">
          Tu contraseña nunca se comparte. Solo tú tendrás acceso.
        </p>
      </div>
    </div>
  )
}
