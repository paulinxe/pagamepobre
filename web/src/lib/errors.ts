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
  DUPLICATE_IDEMPOTENCY_KEY: 'Esta acción ya fue realizada.',

  // Expense validation slugs (message field)
  payer_id_must_be_valid_uuid: 'El identificador del pagador no es válido.',
  payer_not_group_member: 'El pagador no es miembro de este grupo.',
  participant_id_must_be_valid_uuid: 'El identificador de un participante no es válido.',
  at_least_two_participants_required: 'Se necesitan al menos dos participantes.',
  all_participants_must_be_approved_members: 'Todos los participantes deben ser miembros aprobados del grupo.',
  missing_idempotency_key: 'Falta la clave de idempotencia.',

  DISPLAY_NAME_TAKEN: 'Ese nombre ya está en uso en este grupo.',

  // Group / membership slugs (message field)
  caller_not_group_member: 'No eres miembro de este grupo.',
  group_not_found: 'Este grupo no existe o no tienes acceso.',
  member_not_found: 'El miembro no se encontró.',
  invite_token_not_found: 'El enlace de invitación no es válido o ha expirado.',
  already_member_of_group: 'Ya eres miembro de este grupo.',
  group_name_invalid_length: 'El nombre del grupo debe tener entre 2 y 50 caracteres.',
}

/** Maps a stable API error code to a Spanish user-facing string. */
export function getSpanishErrorMessage(code: string): string {
  return ERROR_MESSAGES[code] ?? 'Algo salió mal. Intenta de nuevo.'
}

/**
 * Resolves copy for a failed API call, including HTTP status semantics (e.g. 429 body optional).
 *
 * When the API sends a slug in the `message` field (e.g. VALIDATION_ERROR with
 * message="payer_not_group_member"), that slug is looked up first so the PWA
 * shows a specific Spanish string instead of a generic one.
 */
export function resolveApiErrorMessage(err: ApiError): string {
  // Slug-based lookup: the API may send a machine-readable slug in `message`
  // for fine-grained translation without growing the `code` enum.
  const byMessage = ERROR_MESSAGES[err.message]
  if (byMessage) return byMessage

  if (err.status === 429) {
    const byCode = ERROR_MESSAGES[err.code]
    if (byCode) return byCode
    return es.auth.http.rateLimitedFallback
  }
  return getSpanishErrorMessage(err.code)
}
