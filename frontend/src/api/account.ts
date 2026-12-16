import { csrfHeaders } from './csrf'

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
  adminInviteCode?: string
  email?: string
  emailCode?: string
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
      ...csrfHeaders(init?.method),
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
    method: 'POST',
    body: JSON.stringify(input),
  })
}

export function changePassword(input: {
  oldPassword: string
  newPassword: string
  newPasswordConfirmation: string
}) {
  return request<RecoveryCodeResult>('/api/v1/accounts/current/password', {
    method: 'PUT',
    body: JSON.stringify(input),
  })
}

export interface EmailStatus {
  enabled: boolean
  demo: boolean
  maskedEmail: string
}
export const emailStatus = () => request<EmailStatus>('/api/v1/accounts/current/email')
export const sendRegistrationCode = (username: string, email: string) =>
  request<{ sent: boolean }>('/api/v1/accounts/registration/codes', {
    method: 'POST',
    body: JSON.stringify({ username, email }),
  })
export const sendBindingCode = (email: string, password: string) =>
  request<{ sent: boolean }>('/api/v1/accounts/current/email/codes', {
    method: 'POST',
    body: JSON.stringify({ email, password }),
  })
export const bindEmail = (email: string, code: string) =>
  request<EmailStatus>('/api/v1/accounts/current/email', {
    method: 'PUT',
    body: JSON.stringify({ email, code }),
  })
export const sendResetCode = (username: string) =>
  request<{ accepted: boolean }>('/api/v1/accounts/email-resets/codes', {
    method: 'POST',
    body: JSON.stringify({ username }),
  })
export const resetByEmail = (input: {
  username: string
  code: string
  newPassword: string
  newPasswordConfirmation: string
}) =>
  request<RecoveryCodeResult>('/api/v1/accounts/email-resets', {
    method: 'POST',
    body: JSON.stringify(input),
  })
