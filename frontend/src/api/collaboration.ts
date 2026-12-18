import { sessionFetch } from './session'
import { csrfHeaders } from './csrf'

export type SpaceStatus = 'ACTIVE' | 'DISSOLVED' | 'CLOSED'
export type SpaceRole = 'SPACE_ADMIN' | 'MEMBER'
export type ExecutionMode = 'SINGLE' | 'MULTI'
export type ExecutionStatus = 'NOT_STARTED' | 'IN_PROGRESS' | 'COMPLETED'

export interface Impact { name: string; memberCount: number; taskCount: number; unfinishedCount: number }
export type TransferAction = 'REQUEST' | 'ACCEPT' | 'REJECT' | 'CANCEL'
export type Progress = ExecutionStatus | import('./privateTasks').ProgressChange
export interface Space { deputy?: boolean; adminId: string; creatorName?: string; archivedAt?: string; transferTarget?: string; id: string; creatorId: string; name: string; description?: string; status: SpaceStatus; version: number; createdAt: string; updatedAt: string }
export interface SpaceMember { deputy?: boolean; id: string; spaceId: string; userId: string; username: string; role: SpaceRole; joinedAt: string }
export interface SpaceDetails { space: Space; members: SpaceMember[] }
export interface Invitation { id: string; spaceId: string; spaceName: string; inviteeId:string; inviteeUsername: string; message?: string; status: string; createdAt: string }
export interface SharedTask { lastEditVersion?: number; id: string; creatorId: string; spaceId: string; title: string; requirement?: string; dueAt?: string; dueDate?: string; executionMode: ExecutionMode; overallStatus: ExecutionStatus; version: number; createdAt: string; updatedAt: string }
export interface TaskExecutor { progressMode?:import('./privateTasks').ProgressMode; workload?: number; suspended?: boolean; progressPercent: number | null; taskId: string; userId: string; username: string; status: ExecutionStatus; version: number }
export interface TaskDetails { averageProgress: number | null; task: SharedTask; executors: TaskExecutor[]; deadlineDisplayState: 'NONE' | 'OVERDUE' | 'DUE_SOON' | 'NORMAL' }
export interface TaskComment { replyTo?: string; id: string; authorId: string; authorUsername: string; content: string; createdAt: string }
export interface TaskChange { id: string; operatorUsername: string; changeType: string; beforeJson?: string; afterJson?: string; createdAt: string }
export interface Notification { id: string; state: string; targetType: string; targetId: string; payloadJson: string; createdAt: string }
interface Envelope<T> { data: T; traceId: string }

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const response = await sessionFetch(url, { ...init, credentials: 'include', headers: { Accept: 'application/json', ...(init?.body ? { 'Content-Type': 'application/json' } : {}), ...csrfHeaders(init?.method), ...init?.headers } })
  if (!response.ok) {
    const error = await response.json().catch(() => ({})) as { message?: string }
    throw new Error(error.message || `请求失败：${response.status}`)
  }
  if (response.status === 204) return undefined as T
  return ((await response.json()) as Envelope<T>).data
}
const key = () => crypto.randomUUID()

export const listSpaces = (poll = false) => request<Space[]>('/api/v1/spaces', poll ? { headers: { 'X-AICM-Poll': '1' } } : undefined)
export const getSpace = (id: string) => request<SpaceDetails>(`/api/v1/spaces/${id}`)
export const createSpace = (input: { name: string; description?: string }) => request<Space>('/api/v1/spaces', { method: 'POST', headers: { 'Idempotency-Key': key() }, body: JSON.stringify(input) })
export const updateSpace = (space: Space, input: { name?: string; description?: string; clearDescription?: boolean }) => request<Space>(`/api/v1/spaces/${space.id}`, { method: 'PATCH', headers: { 'If-Match': String(space.version), 'Idempotency-Key': key() }, body: JSON.stringify(input) })
export const getImpact = (space: Space) => request<Impact>('/api/v1/spaces/' + space.id + '/impact')
export const transfer = (space: Space, action: TransferAction, targetId?: string) =>
  request<Space>('/api/v1/spaces/' + space.id + '/transfer', { method: 'POST', headers: { 'If-Match': String(space.version) }, body: JSON.stringify({ action, targetId }) })
export const archive = (space: Space, archived: boolean) =>
  request<Space>('/api/v1/spaces/' + space.id + '/archive', { method: 'POST', headers: { 'If-Match': String(space.version) }, body: JSON.stringify({ archived }) })
export const dissolveSpace = (space: Space, impact: Impact) => request<void>(`/api/v1/spaces/${space.id}?confirmed=true`, { method: 'DELETE', body: JSON.stringify(impact), headers: { 'If-Match': String(space.version) } })
export const inviteMember = (spaceId: string, input: { inviteeAccount: string; message?: string }) => request<Invitation>(`/api/v1/spaces/${spaceId}/invitations`, { method: 'POST', headers: { 'Idempotency-Key': key() }, body: JSON.stringify(input) })
export const removeMember = (spaceId: string, memberId: string) => request<void>(`/api/v1/spaces/${spaceId}/members/${memberId}?confirmed=true`, { method: 'DELETE' })
export const listInvitations = (poll = false) => request<Invitation[]>('/api/v1/invitations', poll ? {headers:{'X-AICM-Poll':'1'}} : undefined)
export const respondInvitation = (id: string, accept: boolean) => request<Invitation>(`/api/v1/invitations/${id}/responses`, { method: 'POST', body: JSON.stringify({ accept }) })

export const listTasks = (spaceId: string) => request<TaskDetails[]>(`/api/v1/spaces/${spaceId}/tasks`)
export const getTask = (id: string) => request<TaskDetails>(`/api/v1/tasks/${id}`)
export const createTask = (input: { spaceId: string; title: string; requirement?: string; dueAt?: string; dueDate?: string; executionMode: ExecutionMode; executorIds: string[]; workloads?: Record<string,number> }) => request<TaskDetails>('/api/v1/tasks', { method: 'POST', headers: { 'Idempotency-Key': key() }, body: JSON.stringify(input) })
export const updateTask = (task: SharedTask, input: { title?: string; requirement?: string; clearRequirement?: boolean; dueAt?: string; clearDueAt?: boolean }) => request<TaskDetails>(`/api/v1/tasks/${task.id}`, { method: 'PATCH', headers: { 'If-Match': String(task.version), 'Idempotency-Key': key() }, body: JSON.stringify(input) })
export const deleteTask = (task: SharedTask) => request<void>(`/api/v1/tasks/${task.id}?confirmed=true`, { method: 'DELETE', headers: { 'If-Match': String(task.version) } })
export const replaceExecutors = (task: SharedTask, executorIds: string[], reason: string,executionMode?:ExecutionMode,workloads?:Record<string,number>) => request<TaskDetails>(`/api/v1/tasks/${task.id}/executors`, { method: 'PUT', headers: { 'If-Match': String(task.version) }, body: JSON.stringify({ executorIds, reason,executionMode,workloads }) })
export const updateOwnStatus = (task: SharedTask, status: Progress, personalVersion?: number) => request<TaskDetails>(`/api/v1/tasks/${task.id}/execution-status`, { method: 'PATCH', headers: { 'If-Match': String(task.version) }, body: JSON.stringify({ personalVersion, ...(typeof status === 'object' ? status : typeof status === 'number' ? { progressPercent: status } : status === 'RESTORE' ? { restore: true } : { status }) }) })
export const listComments = (taskId: string) => request<TaskComment[]>(`/api/v1/tasks/${taskId}/comments`)
export const addComment = (taskId: string, content: string, replyTo?: string) => request<TaskComment>(`/api/v1/tasks/${taskId}/comments`, { method: 'POST', body: JSON.stringify({ content, replyTo }) })
export const listChanges = (taskId: string) => request<TaskChange[]>(`/api/v1/tasks/${taskId}/changes`)
export const unreadNotificationCount = () => request<number>('/api/v1/notifications/unread-count')
export const listNotifications = (page=1,unreadOnly=false,type='',poll=false) => request<{ items: Notification[]; unreadCount: number; total:number }>(`/api/v1/notifications?page=${page}&size=20&unreadOnly=${unreadOnly}&type=${encodeURIComponent(type)}`,poll ? {headers:{'X-AICM-Poll':'1'}} : undefined)
export const markNotificationRead = (id: string) => request<Notification>(`/api/v1/notifications/${id}/read`, { method: 'PATCH' })
export const markAllRead=()=>request<boolean>('/api/v1/notifications/read-all',{method:'PATCH'})
export const listSpaceChanges=(id:string)=>request<TaskChange[]>('/api/v1/spaces/'+id+'/changes')
export const sentInvitations=(id:string)=>request<Invitation[]>('/api/v1/spaces/'+id+'/invitations')
export const cancelInvitation=(id:string,invite:string)=>request<void>('/api/v1/spaces/'+id+'/invitations/'+invite,{method:'DELETE'})
export const leaveSpace=(id:string)=>request<void>('/api/v1/spaces/'+id+'/leave?confirmed=true',{method:'POST'})

export interface Takeover { id:string; spaceId:string; name:string; applicant:string; username:string; reason:string; reviewAfter:string; eligible:boolean; opinions:{username:string;support:boolean;note:string}[] }
export interface Succession { mayApply:boolean; pending?:Takeover }
export interface Reminders { hours:number; email:boolean; verified:boolean; mailAvailable:boolean; details:boolean }
const pollOptions = {headers:{'X-AICM-Poll':'1'}}
const spaceUrl = (id:string) => '/api/v1/spaces/'+id
export const setDeputy = (id:string, user:string, enabled:boolean) =>
  request<boolean>(spaceUrl(id)+'/members/'+user+'/deputy',{method:'PUT',body:JSON.stringify({enabled})})
export const succession = (id:string) => request<Succession>(spaceUrl(id)+'/takeover')
export const takeover = (id:string, action:string, note:string, requestId?:string) =>
  request<boolean>(spaceUrl(id)+'/takeover',{method:'POST',body:JSON.stringify({action,note,requestId})})
const queueUrl = '/api/v1/governance/admin/takeovers'
export const takeovers = () => request<Takeover[]>(queueUrl)
export const reviewTakeover = (r:Takeover, approve:boolean, reason:string) =>
  request<boolean>(queueUrl+'/'+r.spaceId+'/'+r.id,{method:'POST',body:JSON.stringify({approve,reason})})
export const reminderSettings = (settings?:Reminders) => request<Reminders>('/api/v1/notifications/settings',
  settings ? {method:'PUT',body:JSON.stringify({hours:settings.hours,email:settings.email,details:settings.details})} : undefined)
export const syncSpace = (id:string, task?:string) =>
  request<{current:SpaceDetails; tasks:TaskDetails[]; comments:TaskComment[]; changes:TaskChange[]}>(
    spaceUrl(id)+'/sync'+(task?'?task='+encodeURIComponent(task):''),pollOptions)
