export { ApiError } from '../../lib/http'
import { request } from '../../lib/http'

export interface GroupResponse {
  id: string
  name: string
  createdAt: string
}

export async function createGroup(
  token: string,
  name: string,
  displayName: string,
): Promise<GroupResponse> {
  return request<GroupResponse>('/api/v1/groups', {
    method: 'POST',
    token,
    body: { name, displayName },
  })
}

export async function getGroups(token: string): Promise<GroupResponse[]> {
  return request<GroupResponse[]>('/api/v1/groups', {
    method: 'GET',
    token,
  })
}

export async function getGroup(
  token: string,
  id: string,
): Promise<GroupResponse> {
  return request<GroupResponse>(`/api/v1/groups/${id}`, {
    method: 'GET',
    token,
  })
}
