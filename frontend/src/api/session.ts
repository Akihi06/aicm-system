// Notify the shell once the server rejects a protected request. Never replay a write.
export async function sessionFetch(url: string, init?: RequestInit): Promise<Response> {
  const response = await fetch(url, init)
  if (response.status === 401 && typeof window !== 'undefined') {
    window.dispatchEvent(new Event('aicm-session-ended'))
  }
  return response
}
