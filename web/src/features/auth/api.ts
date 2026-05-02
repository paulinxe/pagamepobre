export { ApiError } from '../../lib/http'
import { request } from '../../lib/http'

export async function register(password: string): Promise<{ userId: string; accessToken: string }> {
  return request<{ userId: string; accessToken: string }>('/api/v1/register', {
    method: 'POST',
    body: { password },
  })
}

export async function reauthenticate(userId: string, password: string): Promise<{ userId: string; accessToken: string }> {
  return request<{ userId: string; accessToken: string }>('/api/v1/register', {
    method: 'POST',
    body: { userId, password },
  })
}
