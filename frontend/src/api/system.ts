import { sessionFetch } from './session'
export type HealthState = 'UP' | 'DOWN'

export interface DependencyStatus {
  status: HealthState
  detail?: string
}

export interface SystemStatus {
  application: DependencyStatus
  database: DependencyStatus
  ai: DependencyStatus
}

interface ApiResponse<T> {
  data: T
  traceId: string
}

export async function getSystemStatus(): Promise<ApiResponse<SystemStatus>> {
  const response = await sessionFetch('/api/v1/system/status', {
    credentials: 'include',
    headers: { Accept: 'application/json' },
  })

  if (!response.ok) {
    throw new Error(`系统状态查询失败：${response.status}`)
  }

  return response.json() as Promise<ApiResponse<SystemStatus>>
}

