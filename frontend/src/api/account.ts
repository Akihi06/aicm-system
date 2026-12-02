export interface Account {
  id: string
  username: string
}

export interface RecoveryCodeResult {
  recoveryCode: string
  recoveryCodeNotice: string
}

interface ApiResponse<T> {
  data: T
  traceId: string
}

interface ApiErrorResponse {
  message?: string
}

export interface RegisterAccountInput {
  username: string
  password: string
  passwordConfirmation: string
}

export interface LoginInput {
  username: string
  password: string
}

async function request<T>(url: string, init?: RequestInit): Promise<ApiResponse<T>> {
  const response = await fetch(url, {
    ...init,
    credentials: 'include',
    headers: {
      Accept: 'application/json',
      ...(init?.body ? { 'Content-Type': 'application/json' } : {}),
      ...init?.headers,
    },
  })

  if (!response.ok) {
    const error = (await response.json().catch(() => ({}))) as ApiErrorResponse
    throw new Error(error.message || `请求失败：${response.status}`)
  }

  return response.json() as Promise<ApiResponse<T>>
}

export function registerAccount(input: RegisterAccountInput) {
  return request<{ account: Account } & RecoveryCodeResult>('/api/v1/accounts', {
    method: 'POST',
    body: JSON.stringify(input),
  })
}

export function login(input: LoginInput) {
  return request<Account>('/api/v1/sessions', {
    method: 'POST',
    body: JSON.stringify(input),
  })
}

export function getCurrentAccount() {
  return request<Account>('/api/v1/sessions/current')
}

export function logout() {
  return request<{ loggedOut: boolean }>('/api/v1/sessions/current', { method: 'DELETE' })
}

export function resetPassword(input: {
  username: string
  recoveryCode: string
  newPassword: string
  newPasswordConfirmation: string
}) {
  return request<RecoveryCodeResult>('/api/v1/accounts/password-resets', {
    method: 'POST', body: JSON.stringify(input),
  })
}

export function changePassword(input: {
  oldPassword: string
  newPassword: string
  newPasswordConfirmation: string
}) {
  return request<RecoveryCodeResult>('/api/v1/accounts/current/password', {
    method: 'PUT', body: JSON.stringify(input),
  })
}
