const API_BASE = import.meta.env.VITE_API_BASE as string

export const REFRESH_PATH = '/api/v1/refresh'

export class ApiError extends Error {
  readonly code: string
  readonly status: number

  constructor(code: string, message: string, status: number = 0) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
  }
}

type RequestOptions = {
  method?: string
  token?: string | null
  body?: unknown
  headers?: Record<string, string>
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', token, body } = options

  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
  }
  if (token) {
    headers['Authorization'] = `Bearer ${token}`
  }
  if (options.headers) {
    Object.assign(headers, options.headers)
  }

  let response: Response
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    })
  } catch {
    throw new ApiError('NETWORK_ERROR', 'Network error')
  }

  if (response.ok) {
    if (response.status === 204) {
      return undefined as T
    }
    return response.json() as Promise<T>
  }

  let code = 'UNKNOWN_ERROR'
  let message = 'Unknown error'
  try {
    const errorBody = (await response.json()) as { code?: string; message?: string }
    code = errorBody.code ?? code
    message = errorBody.message ?? message
  } catch {
    // non-JSON error body — keep defaults
  }
  throw new ApiError(code, message, response.status)
}

export async function refreshAccessToken(): Promise<{ accessToken: string }> {
  let response: Response
  try {
    response = await fetch(`${API_BASE}${REFRESH_PATH}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: '{}',
      credentials: 'include',
    })
  } catch {
    throw new ApiError('NETWORK_ERROR', 'Network error')
  }

  if (response.ok) {
    return response.json() as Promise<{ accessToken: string }>
  }

  let code = 'UNKNOWN_ERROR'
  let message = 'Unknown error'
  try {
    const errorBody = (await response.json()) as { code?: string; message?: string }
    code = errorBody.code ?? code
    message = errorBody.message ?? message
  } catch {
    // non-JSON error body — keep defaults
  }
  throw new ApiError(code, message, response.status)
}
