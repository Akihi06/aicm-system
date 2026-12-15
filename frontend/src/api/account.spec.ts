import { afterEach, describe, expect, it, vi } from 'vitest'
import { registerAccount, login, sendResetCode, resetByEmail, bindEmail } from './account'

describe('account API', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('sends an optional admin invitation only in the registration body', async () => {
    const mock = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ data: {} }) })
    vi.stubGlobal('fetch', mock)
    const form = { username: 'alice', password: 'example123', passwordConfirmation: 'example123' }
    await registerAccount({ ...form, adminInviteCode: undefined })
    await registerAccount({ ...form, adminInviteCode: 'example-code' })
    expect(mock.mock.calls.map(([url]) => url)).toEqual(['/api/v1/accounts', '/api/v1/accounts'])
    expect(JSON.parse(mock.mock.calls[0][1].body)).toEqual(form)
    expect(JSON.parse(mock.mock.calls[1][1].body).adminInviteCode).toBe('example-code')
  })

  it('creates a cookie-backed session', async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: () =>
        Promise.resolve({
          data: { id: 'account-1', username: 'akihi06' },
          traceId: 'trace-1',
        }),
    })
    vi.stubGlobal('fetch', fetchMock)

    const response = await login({ username: 'akihi06', password: 'correct horse battery staple' })

    expect(response.data.username).toBe('akihi06')
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/v1/sessions',
      expect.objectContaining({
        method: 'POST',
        credentials: 'include',
      }),
    )
  })

  it('keeps email, one-time codes and passwords out of request URLs', async () => {
    const mock = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ data: {} }) })
    vi.stubGlobal('fetch', mock)
    await sendResetCode('student')
    await bindEmail('student@aicm.test', '012345')
    await resetByEmail({
      username: 'student',
      code: '012345',
      newPassword: 'example',
      newPasswordConfirmation: 'example',
    })
    expect(mock.mock.calls.map(([url]) => url)).toEqual([
      '/api/v1/accounts/email-resets/codes',
      '/api/v1/accounts/current/email',
      '/api/v1/accounts/email-resets',
    ])
    expect(JSON.parse(mock.mock.calls[0][1].body)).toEqual({ username: 'student' })
    expect(JSON.parse(mock.mock.calls[2][1].body).code).toBe('012345')
  })

  it('surfaces the safe server error message', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue({
        ok: false,
        status: 401,
        json: () => Promise.resolve({ message: '用户名或密码错误' }),
      }),
    )

    await expect(login({ username: 'akihi06', password: 'wrong' })).rejects.toThrow('用户名或密码错误')
  })
})
