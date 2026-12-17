import { sessionFetch } from './session'
import { csrfHeaders } from './csrf'

interface Envelope<T> {
  data: T
  traceId: string
}
async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const r = await sessionFetch(url, {
    ...init,
    credentials: 'include',
    headers: {
      Accept: 'application/json',
      ...(init?.body && !(init.body instanceof FormData) ? { 'Content-Type': 'application/json' } : {}),
      ...csrfHeaders(init?.method),
      ...init?.headers,
    },
  })
  if (!r.ok) {
    const e = (await r.json().catch(() => ({}))) as { message?: string }
    throw new Error(e.message || `请求失败：${r.status}`)
  }
  return ((await r.json()) as Envelope<T>).data
}
export interface Report {
  space_name?: string | null
  current_snapshot_json?: string
  has_attachment?: boolean
  report_id: string
  space_id: string
  target_type: string
  target_id: string
  category: string
  expected_action: string
  priority: string
  priority_reason?: string
  report_status: string
  reviewed_at?: string
  actual_action?: string
  review_reason?: string
  created_at: string
  same_target_count?: number
  description_text?: string
  evidence_snapshot_json?: string
}
export interface Action {
  space_name?: string | null
  target_type: string
  action_id: string
  report_id: string
  action_type: string
  action_status: string
  result_text: string
  created_at: string
  appeal_id?: string
  appeal_status?: string
  recovery_result?: string
  appeal_reason?: string
}
export interface Appeal {
  space_name?: string | null
  current_snapshot_json?: string
  has_attachment?: boolean
  has_report_attachment?: boolean
  report_id: string
  pre_state_json: string
  evidence_snapshot_json: string
  appeal_id: string
  action_id: string
  appellant_id: string
  reason_text: string
  appeal_status: string
  created_at: string
  action_type: string
  result_text: string
  original_reviewer: string
  original_reason: string
}
export const getRole = () => request<{ systemAdmin: boolean; superAdmin: boolean }>('/api/v1/governance/me')
export const listMyReports = () => request<Report[]>('/api/v1/governance/reports/mine')
export const listMyActions = () => request<Action[]>('/api/v1/governance/actions/mine')
export const submitReport = (
  input: {
    spaceId: string
    targetType: string
    targetId: string
    category: string
    description: string
    expectedAction: string
  },
  file?: File | null,
) => {
  if (!file)
    return request<Report>('/api/v1/governance/reports', { method: 'POST', body: JSON.stringify(input) })
  const f = new FormData()
  Object.entries(input).forEach(([k, v]) => f.append(k, v))
  f.append('attachment', file)
  return request<Report>('/api/v1/governance/reports-with-attachment', { method: 'POST', body: f })
}
export const submitAppeal = (actionId: string, reason: string, file?: File | null) => {
  if (!file)
    return request<Record<string, unknown>>('/api/v1/governance/appeals', {
      method: 'POST',
      body: JSON.stringify({ actionId, reason }),
    })
  const f = new FormData()
  f.append('actionId', actionId)
  f.append('reason', reason)
  f.append('attachment', file)
  return request<Record<string, unknown>>('/api/v1/governance/appeals-with-attachment', {
    method: 'POST',
    body: f,
  })
}
export const listPendingReports = () => request<Report[]>('/api/v1/governance/admin/reports')
export const reviewReport = (
  id: string,
  input: {
    decision: string
    action?: string
    reason: string
    malicious?: boolean
    restrictionDays?: number
    maliciousEvidence?: string
  },
) =>
  request<Report>(`/api/v1/governance/admin/reports/${id}/review`, {
    method: 'POST',
    body: JSON.stringify(input),
  })
export const adjustPriority = (id: string, priority: string, reason: string) =>
  request<Report>(`/api/v1/governance/admin/reports/${id}/priority`, {
    method: 'PATCH',
    body: JSON.stringify({ priority, reason }),
  })
export const listPendingAppeals = () => request<Appeal[]>('/api/v1/governance/admin/appeals')
export const reviewAppeal = (id: string, decision: string, reason: string) =>
  request<Record<string, unknown>>(`/api/v1/governance/admin/appeals/${id}/review`, {
    method: 'POST',
    body: JSON.stringify({ decision, reason }),
  })
export const recentSpaces = () =>
  request<{ space_id: string; name: string; ended_at: string }[]>('/api/v1/governance/recent-spaces')
export const systemStatus = () =>
  request<Record<'application' | 'database' | 'ai', { status: string; detail: string }>>(
    '/api/v1/system/status',
  )
export interface ReviewRecord {
  kind: 'REPORT' | 'APPEAL'
  record_id: string
  report_id: string
  target_type: string
  category: string
  action_type: string
  outcome: string
  review_reason: string
  recovery_result?: string
  reviewer: string
  reviewed_at: string
}
export const listHistory = () => request<ReviewRecord[]>('/api/v1/governance/admin/history')
export interface PastTarget {
  kind: string
  id: string
  label: string
}
export const recentTargets = (id: string) =>
  request<PastTarget[]>('/api/v1/governance/recent-spaces/' + id + '/targets')

export interface AdminAccount {
  id: string
  username: string
  superAdmin: boolean
  status: 'ACTIVE' | 'DISABLED'
  createdAt: string
}
const admins = '/api/v1/governance/admin/accounts'
export const listAdmins = () => request<AdminAccount[]>(admins)
export const setAdminEnabled = (id: string, enabled: boolean) =>
  request<boolean>(admins + '/' + encodeURIComponent(id), {
    method: 'PATCH',
    body: JSON.stringify({ enabled }),
  })
export const deleteAdmin = (id: string) =>
  request<boolean>(admins + '/' + encodeURIComponent(id), { method: 'DELETE' })

export interface AdminInvitation {
  id: string
  createdAt: string
  expiresAt: string
  status: 'ACTIVE' | 'USED' | 'EXPIRED' | 'REVOKED'
  username: string | null
  usedAt: string | null
}
export interface IssuedInvitation {
  id: string
  code: string
  expiresAt: string
}
const invitations = '/api/v1/governance/admin/invitations'
export const listAdminInvitations = () => request<AdminInvitation[]>(invitations)
export const issueAdminInvitation = () => request<IssuedInvitation>(invitations, { method: 'POST' })
export const revokeAdminInvitation = (id: string) =>
  request<boolean>(invitations + '/' + encodeURIComponent(id), { method: 'DELETE' })
export interface AuditEvent {
  operation_type: string
  target_type: string
  outcome: string
  created_at: string
  trace_id: string | null
  username: string | null
}
export const listAudit = (trace: string) =>
  request<AuditEvent[]>('/api/v1/governance/admin/audit?trace=' + encodeURIComponent(trace))
