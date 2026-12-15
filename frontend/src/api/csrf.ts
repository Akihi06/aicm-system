import { ref } from 'vue'

export const emailEnabled = ref(import.meta.env.VITE_AICM_CLOUD !== 'true')
let initialization: Promise<void> | null = null
let csrfToken = ''

export function initializeCsrf(): Promise<void> {
  if (!initialization) {
    initialization = fetch('/api/v1/csrf', { credentials: 'include' }).then(async response => {
      if (!response.ok) throw new Error(`CSRF 初始化失败：${response.status}`)
      const envelope = await response.json() as { data?: { token?: string; emailEnabled?: boolean } }
      if (typeof envelope.data?.emailEnabled === 'boolean') emailEnabled.value = envelope.data.emailEnabled
      csrfToken = envelope.data?.token || ''
      if (!csrfToken) throw new Error('CSRF 初始化响应缺少令牌')
    }).catch(error => {
      initialization = null
      throw error
    })
  }
  return initialization
}

export async function refreshCsrf(): Promise<void> {
  initialization = null
  csrfToken = ''
  await initializeCsrf()
}

export function csrfHeaders(method = 'GET'): Record<string, string> {
  if (['GET', 'HEAD', 'OPTIONS'].includes(method.toUpperCase())) return {}
  return csrfToken ? { 'X-CSRF-TOKEN': csrfToken } : {}
}
