import { useState, useEffect } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../../app/providers'
import { reauthenticate, ApiError } from './api'
import { resolveApiErrorMessage } from '../../lib/errors'
import { Button, Input, Label } from '../../components/ui'
import es from '../../locales/es.json'

const t = es.auth.returningUser
const help = es.auth.help

const PASSWORD_MIN_LENGTH = 8
const PASSWORD_MAX_LENGTH = 64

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

  async function handleSubmit(e: React.SyntheticEvent) {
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
      const returnTo = sessionStorage.getItem('returnTo') ?? '/'
      sessionStorage.removeItem('returnTo')
      navigate(returnTo, { replace: true })
    } catch (err) {
      if (err instanceof ApiError) {
        setError(resolveApiErrorMessage(err))
      } else {
        setError(t.errorGeneric)
      }
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="flex flex-col items-center justify-center min-h-screen-safe bg-gradient-to-br from-background via-background to-[oklch(0.65_0.15_185/0.05)] px-6 py-12">
      <div className="text-center">
        <h1 className="text-2xl font-bold text-foreground">pagamepobre</h1>
        <p className="text-sm text-muted-foreground mt-1">Gastos justos entre amigos</p>
      </div>

      <div className="flex flex-col items-center justify-center flex-1 w-full max-w-sm">
        <div className="w-full bg-card rounded-2xl p-6 shadow-sm border border-border">
          <h2 className="text-xl font-bold text-foreground mb-2">{t.title}</h2>
          <p className="text-sm text-muted-foreground mb-6">{t.subtitle}</p>

          <form onSubmit={handleSubmit} className="space-y-4" noValidate>
            <div>
              <Label htmlFor="password" className="mb-2">
                {t.passwordLabel}
              </Label>
              <Input
                id="password"
                type="password"
                autoComplete="current-password"
                maxLength={PASSWORD_MAX_LENGTH}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                disabled={loading}
                placeholder="••••••••"
              />
              <p className="text-xs text-muted-foreground mt-1">{t.passwordHint}</p>
            </div>

            <p className="text-center">
              <Link
                to="/ayuda/sin-recuperacion"
                className="text-sm text-muted-foreground underline-offset-4 hover:text-foreground hover:underline focus:outline-none focus-visible:ring-2 focus-visible:ring-ring rounded-sm"
              >
                {help.linkText}
              </Link>
            </p>

            {error && (
              <p role="alert" className="text-sm text-destructive">
                {error}
              </p>
            )}

            <Button
              type="submit"
              disabled={loading}
              className="w-full h-14 text-base"
            >
              {loading ? t.loading : t.submitButton}
            </Button>
          </form>
        </div>
      </div>
    </div>
  )
}
