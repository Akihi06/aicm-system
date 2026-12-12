import { afterEach, describe, expect, it, vi } from 'vitest'
import { login } from './account'

describe('account API', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('creates a cookie-backed session', async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: () => Promise.resolve({
        data: { id: 'account-1', username: 'akihi06' },
        traceId: 'trace-1',
      }),
    })
    vi.stubGlobal('fetch', fetchMock)

    const response = await login({ username: 'akihi06', password: 'correct horse battery staple' })

    expect(response.data.username).toBe('akihi06')
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/sessions', expect.objectContaining({
      method: 'POST',
      credentials: 'include',
    }))
  })

  it('surfaces the safe server error message', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({
      ok: false,
      status: 401,
      json: () => Promise.resolve({ message: '用户名或密码错误' }),
    }))

    await expect(login({ username: 'akihi06', password: 'wrong' }))
      .rejects.toThrow('用户名或密码错误')
  })
})
