const ERROR_MESSAGES: Record<string, string> = {
  VALIDATION_ERROR: 'La contraseña no es válida.',
  REGISTER_USER_ID_NOT_ALLOWED: 'Esta ruta es solo para registro inicial.',
  LOGIN_FAILED: 'No pudimos verificar tu acceso. Intenta de nuevo.',
  NETWORK_ERROR: 'Sin conexión. Verifica tu red.',
  REFRESH_TOKEN_INVALID: 'Tu sesión ha expirado. Vuelve a entrar.',
}

/** Maps a stable API error code to a Spanish user-facing string. */
export function getSpanishErrorMessage(code: string): string {
  return ERROR_MESSAGES[code] ?? 'Algo salió mal. Intenta de nuevo.'
}
