import type { ExecutionStatus } from './collaboration'

export type TaskSource = 'PRIVATE' | 'SHARED'
export type DeadlineState = 'COMPLETED' | 'NO_DEADLINE' | 'OVERDUE' | 'ACTIVE'

export interface PrivateTask {
  id: string
  ownerId: string
  title: string
  requirement?: string
  dueAt?: string
  progressPercent: number
  status: ExecutionStatus
  source: 'MANUAL' | 'AI_CONFIRMED'
  version: number
  createdAt: string
  updatedAt: string
}

export interface MyTask {
  id: string
  source: TaskSource
  title: string
  requirement?: string
  dueAt?: string
  status: ExecutionStatus
  progressPercent?: number
  spaceId?: string
  spaceName?: string
  version?: number
  createdAt: string
  deadlineState: DeadlineState
}

interface Envelope<T> { data: T; traceId: string }

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const response = await fetch(url, {
    ...init,
    credentials: 'include',
    headers: { Accept: 'application/json', ...(init?.body ? { 'Content-Type': 'application/json' } : {}), ...init?.headers },
  })
  if (!response.ok) {
    const error = await response.json().catch(() => ({})) as { message?: string }
    throw new Error(error.message || `请求失败：${response.status}`)
  }
  if (response.status === 204) return undefined as T
  return ((await response.json()) as Envelope<T>).data
}

type Filters = { keyword?: string; status?: ExecutionStatus | ''; dueFrom?: string; dueTo?: string }
function query(filters: Filters) {
  const search = new URLSearchParams()
  if (filters.keyword?.trim()) search.set('keyword', filters.keyword.trim())
  if (filters.status) search.set('status', filters.status)
  if (filters.dueFrom) search.set('dueFrom', filters.dueFrom)
  if (filters.dueTo) search.set('dueTo', filters.dueTo)
  return search.size ? `?${search}` : ''
}

export const listMyTasks = (filters: Filters = {}) => request<MyTask[]>(`/api/v1/my-tasks${query(filters)}`)
export const createPrivateTask = (input: { title: string; requirement?: string; dueAt?: string }) => request<PrivateTask>('/api/v1/private-tasks', { method: 'POST', headers: { 'Idempotency-Key': crypto.randomUUID() }, body: JSON.stringify(input) })
export const updatePrivateTask = (task: MyTask, input: { title?: string; requirement?: string; clearRequirement?: boolean; dueAt?: string; clearDueAt?: boolean }) => request<PrivateTask>(`/api/v1/private-tasks/${task.id}`, { method: 'PATCH', headers: { 'If-Match': String(task.version) }, body: JSON.stringify(input) })
export const updatePrivateProgress = (task: MyTask, progressPercent: number) => request<PrivateTask>(`/api/v1/private-tasks/${task.id}/progress`, { method: 'PATCH', headers: { 'If-Match': String(task.version) }, body: JSON.stringify({ progressPercent }) })
export const deletePrivateTask = (task: MyTask) => request<void>(`/api/v1/private-tasks/${task.id}?confirmed=true`, { method: 'DELETE', headers: { 'If-Match': String(task.version) } })
