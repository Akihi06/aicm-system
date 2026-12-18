import { createOnce, UnknownResult } from './createOnce'
import { sessionFetch } from './session'
import type { ExecutionStatus } from './collaboration'
import { csrfHeaders } from './csrf'

export type TaskSource = 'PRIVATE' | 'SHARED'
export type DeadlineState = 'COMPLETED' | 'NO_DEADLINE' | 'OVERDUE' | 'DUE_SOON' | 'ACTIVE'

export type ProgressMode = 'MANUAL' | 'SIMPLE' | 'STEPS'
export interface ProgressInput { progressMode?:ProgressMode; progressPercent?:number; confirmIncomplete?:boolean }
export type ProgressChange = number | 'RESTORE' | ProgressInput
export interface ProgressEvent {
  oldMode:ProgressMode; newMode:ProgressMode; oldPercent:number|null; newPercent:number|null; at:string; byMe:boolean
}
export const progressHistory = (shared:boolean,id:string) =>
  request<ProgressEvent[]>('/api/v1/'+(shared?'tasks':'private-tasks')+'/'+id+'/steps/history')
export interface PrivateTask {
  progressMode?: ProgressMode
  id: string
  ownerId: string
  title: string
  requirement?: string
  dueAt?: string
  dueDate?: string
  progressPercent: number
  status: ExecutionStatus
  source: 'MANUAL' | 'AI_CONFIRMED'
  version: number
  createdAt: string
  updatedAt: string
}

export interface MyTask {
  lastEditVersion?:number
  progressMode?: ProgressMode
  id: string
  source: TaskSource
  title: string
  requirement?: string
  dueAt?: string
  dueDate?: string
  status: ExecutionStatus
  personalVersion?: number
  teamSize?: number
  teamDone?: number
  progressPercent?: number | null
  spaceId?: string
  spaceName?: string
  version?: number
  createdAt: string
  deadlineState: DeadlineState
}

interface Envelope<T> { data: T; traceId: string }

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const response = await sessionFetch(url, {
    ...init,
    credentials: 'include',
    headers: { Accept: 'application/json', ...(init?.body ? { 'Content-Type': 'application/json' } : {}), ...csrfHeaders(init?.method), ...init?.headers },
  })
  if (response.status >= 500 && init?.method === "POST" && url === "/api/v1/private-tasks") throw new UnknownResult("服务暂时不可用，请稍后重试")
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

export const listMyTasks = (filters: Filters = {}, poll = false) =>
  request<MyTask[]>(`/api/v1/my-tasks${query(filters)}`, poll ? {headers:{'X-AICM-Poll':'1'}} : undefined)

export interface TaskQuery extends Filters {
  page: number
  size: number
  view: string
  source: string
  sort: string
  stars: string[]
  calendarMonth?: string
  selectedDay?: string
}
export interface TaskPage {
  starred?: string[]
  days?: Record<string, number>
  items: MyTask[]
  total: number
  page: number
  counts: Record<string, number>
  nearest?: MyTask
}
export const taskPage = (input: TaskQuery, poll = false) =>
  request<TaskPage>('/api/v1/my-tasks/page', {
    method: 'POST', body: JSON.stringify(input), headers: poll ? {'X-AICM-Poll':'1'} : {},
  })
export const privateDetail = (id: string) =>
  request<PrivateTask>('/api/v1/private-tasks/' + encodeURIComponent(id))
export const createPrivateTask = (input: ProgressInput & { title: string; requirement?: string; dueAt?: string }, submit = createOnce()) => submit(JSON.stringify(input), key => request<PrivateTask>('/api/v1/private-tasks', { method: 'POST', headers: { 'Idempotency-Key': key }, body: JSON.stringify(input) }))
export const updatePrivateTask = (task: MyTask, input: ProgressInput & { title?: string; requirement?: string; clearRequirement?: boolean; dueAt?: string; clearDueAt?: boolean }) => request<PrivateTask>(`/api/v1/private-tasks/${task.id}`, { method: 'PATCH', headers: { 'If-Match': String(task.version) }, body: JSON.stringify(input) })
export const updatePrivateProgress = (task: MyTask, progressPercent: ProgressChange) => request<PrivateTask>(`/api/v1/private-tasks/${task.id}/progress`, { method: 'PATCH', headers: { 'If-Match': String(task.version) }, body: JSON.stringify(typeof progressPercent === 'object' ? progressPercent : progressPercent === 'RESTORE' ? { restore: true } : { progressPercent }) })
export const deletePrivateTask = (task: MyTask) => request<void>(`/api/v1/private-tasks/${task.id}?confirmed=true`, { method: 'DELETE', headers: { 'If-Match': String(task.version) } })

export const setStar = (id:string,enabled:boolean) => request<boolean>('/api/v1/my-tasks/'+id+'/star',
  {method:'PUT',body:JSON.stringify({enabled})})
export const importStars = (ids:string[]) => request<boolean>('/api/v1/my-tasks/stars/import',
  {method:'POST',body:JSON.stringify({ids})})
export interface Step { id:string; title:string; assignee?:string; done:boolean; version:number }
export function steps(shared:boolean,taskId:string,method='GET',step?:Step,body?:object) {
  return request<Step[]>('/api/v1/'+(shared?'tasks':'private-tasks')+'/'+taskId+'/steps'+(step?'/'+step.id:''),{
    method,headers:step?{'If-Match':String(step.version)}:{},body:body?JSON.stringify(body):undefined,
  })
}
