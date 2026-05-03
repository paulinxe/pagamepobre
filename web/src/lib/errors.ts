import es from '../locales/es.json'
import { ApiError } from './http'

const ERROR_MESSAGES: Record<string, string> = {
  VALIDATION_ERROR: 'La contraseña no es válida.',
  REGISTER_USER_ID_NOT_ALLOWED: 'Esta ruta es solo para registro inicial.',
  LOGIN_FAILED: 'No pudimos verificar tu acceso. Intenta de nuevo.',
  NETWORK_ERROR: 'Sin conexión. Verifica tu red.',
  REFRESH_TOKEN_INVALID: 'Tu sesión ha expirado. Vuelve a entrar.',
  RATE_LIMITED: es.auth.http.rateLimited,
  TOO_MANY_REQUESTS: es.auth.http.rateLimited,
  FORBIDDEN: es.groups.hub.notFound,
  NOT_FOUND: es.groups.hub.notFound,
  UNAUTHORIZED: 'Tu sesión ha expirado. Vuelve a entrar.',
}

/** Maps a stable API error code to a Spanish user-facing string. */
export function getSpanishErrorMessage(code: string): string {
  return ERROR_MESSAGES[code] ?? 'Algo salió mal. Intenta de nuevo.'
}

/**
 * Resolves copy for a failed API call, including HTTP status semantics (e.g. 429 body optional).
 */
export function resolveApiErrorMessage(err: ApiError): string {
  if (err.status === 429) {
    const byCode = ERROR_MESSAGES[err.code]
    if (byCode) return byCode
    return es.auth.http.rateLimitedFallback
  }
  return getSpanishErrorMessage(err.code)
}
