const API_BASE = import.meta.env.VITE_API_BASE as string

export class ApiError extends Error {
  readonly code: string

  constructor(code: string, message: string) {
    super(message)
    this.name = 'ApiError'
    this.code = code
  }
}

/**
 * POST /api/v1/register — first-visit registration.
 * Sends only { password }; no userId, no Authorization header.
 * The HttpOnly refresh cookie is set automatically by the browser from the Set-Cookie response header.
 */
export async function register(password: string): Promise<{ userId: string; accessToken: string }> {
  let response: Response
  try {
    response = await fetch(`${API_BASE}/api/v1/register`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ password }),
    })
  } catch {
    throw new ApiError('NETWORK_ERROR', 'Network error')
  }

  if (response.status === 201) {
    return response.json() as Promise<{ userId: string; accessToken: string }>
  }

  let code = 'UNKNOWN_ERROR'
  let message = 'Unknown error'
  try {
    const body = await response.json() as { code?: string; message?: string }
    code = body.code ?? code
    message = body.message ?? message
  } catch {
    // non-JSON error body — keep defaults
  }
  throw new ApiError(code, message)
}
