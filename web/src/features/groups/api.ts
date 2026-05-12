export { ApiError } from '../../lib/http'
import { request } from '../../lib/http'

export interface GroupResponse {
  id: string
  name: string
  createdAt: string
  endsAt?: string
  creatorId?: string
}

export interface PendingMember {
  id: string
  displayName: string
  requestedAt: string
}

export interface RosterMember {
  id: string
  userId: string | null
  displayName: string
  joinedAt: string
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

export async function postInvite(
  token: string,
  groupId: string,
): Promise<{ token: string }> {
  return request<{ token: string }>(`/api/v1/groups/${groupId}/invites`, {
    method: 'POST',
    token,
  })
}

export async function getInvitePreview(
  inviteToken: string,
  accessToken: string,
): Promise<{
  groupId: string
  groupName: string
  unlinkedMembers: Array<{ id: string; displayName: string }>
}> {
  return request<{
    groupId: string
    groupName: string
    unlinkedMembers: Array<{ id: string; displayName: string }>
  }>(
    `/api/v1/invites/${inviteToken}`,
    { method: 'GET', token: accessToken },
  )
}

export async function postJoin(
  inviteToken: string,
  displayName: string,
  accessToken: string,
): Promise<{ status: string }> {
  return request<{ status: string }>(`/api/v1/invites/${inviteToken}/join`, {
    method: 'POST',
    token: accessToken,
    body: { displayName },
  })
}

export async function getPendingMembers(
  token: string,
  groupId: string,
): Promise<{ members: PendingMember[] }> {
  return request<{ members: PendingMember[] }>(
    `/api/v1/groups/${groupId}/members/pending`,
    { method: 'GET', token },
  )
}

export async function approveMember(
  token: string,
  groupId: string,
  memberId: string,
): Promise<{ status: string }> {
  return request<{ status: string }>(
    `/api/v1/groups/${groupId}/members/${memberId}/approve`,
    { method: 'POST', token },
  )
}

export async function declineMember(
  token: string,
  groupId: string,
  memberId: string,
): Promise<void> {
  return request<void>(
    `/api/v1/groups/${groupId}/members/${memberId}`,
    { method: 'DELETE', token },
  )
}

export async function getGroupMembers(
  token: string,
  groupId: string,
): Promise<{ members: RosterMember[] }> {
  return request<{ members: RosterMember[] }>(
    `/api/v1/groups/${groupId}/members`,
    { method: 'GET', token },
  )
}

export async function addGhostMember(
  token: string,
  groupId: string,
  displayName: string,
): Promise<{ id: string; displayName: string }> {
  return request<{ id: string; displayName: string }>(
    `/api/v1/groups/${groupId}/members`,
    { method: 'POST', token, body: { displayName } },
  )
}

export async function postClaimGhostMember(
  inviteToken: string,
  memberId: string,
  accessToken: string,
): Promise<{ status: string }> {
  return request<{ status: string }>(`/api/v1/invites/${inviteToken}/claim`, {
    method: 'POST',
    token: accessToken,
    body: { memberId },
  })
}

export interface CreateExpenseResponse {
  id: string
  groupId: string
  amountCents: number
  description: string
  payerId: string
  participantIds: string[]
  createdAt: string
  updatedAt: string | null
}

export interface UpdateExpenseResponse {
  id: string
  groupId: string
  amountCents: number
  description: string
  payerId: string
  participantIds: string[]
  createdAt: string
  updatedAt: string
}

export async function createExpense(
  token: string,
  groupId: string,
  idempotencyKey: string,
  body: { payerId: string; amountCents: number; description: string; participantIds: string[] },
): Promise<CreateExpenseResponse> {
  return request<CreateExpenseResponse>(`/api/v1/groups/${groupId}/expenses`, {
    method: 'POST',
    token,
    body,
    headers: { 'Idempotency-Key': idempotencyKey },
  })
}

export interface ExpenseListItem {
  id: string
  groupId: string
  payerId: string
  payerDisplayName: string | null
  amountCents: number
  description: string
  participantIds: string[]
  createdAt: string
  updatedAt: string | null
}

export interface ListExpensesResponse {
  items: ExpenseListItem[]
  nextCursor: string | null
  totalAmountCents: number
}

export async function getExpenses(
  token: string,
  groupId: string,
  cursor?: string | null,
  pageSize?: number,
): Promise<ListExpensesResponse> {
  const params = new URLSearchParams()
  if (cursor) params.set('cursor', cursor)
  if (pageSize) params.set('pageSize', String(pageSize))
  const qs = params.toString() ? `?${params.toString()}` : ''
  return request<ListExpensesResponse>(`/api/v1/groups/${groupId}/expenses${qs}`, {
    method: 'GET',
    token,
  })
}

export async function deleteExpense(
  token: string,
  groupId: string,
  expenseId: string,
): Promise<void> {
  return request<void>(
    `/api/v1/groups/${groupId}/expenses/${expenseId}`,
    { method: 'DELETE', token },
  )
}

export async function updateExpense(
  token: string,
  groupId: string,
  expenseId: string,
  body: { payerId: string; amountCents: number; description: string; participantIds: string[] },
): Promise<UpdateExpenseResponse> {
  return request<UpdateExpenseResponse>(
    `/api/v1/groups/${groupId}/expenses/${expenseId}`,
    { method: 'PUT', token, body },
  )
}

export interface BalanceEntry {
  memberId: string
  displayName: string
  netBalanceCents: number
}

export interface GroupBalancesResponse {
  entries: BalanceEntry[]
}

export async function getGroupBalances(
  token: string,
  groupId: string,
): Promise<GroupBalancesResponse> {
  return request<GroupBalancesResponse>(
    `/api/v1/groups/${groupId}/balances`,
    { method: 'GET', token },
  )
}
