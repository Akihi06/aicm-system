import { afterEach, describe, expect, it, vi } from 'vitest'
import { csrfHeaders } from './csrf'

describe('CSRF headers', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('sends the initialized CSRF token on state-changing requests', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: () => Promise.resolve({ data: { token: 'token-value' } }) }))
    const { refreshCsrf } = await import('./csrf')
    await refreshCsrf()
    expect(csrfHeaders('POST')).toEqual({ 'X-CSRF-TOKEN': 'token-value' })
  })

  it('does not send a token on safe requests', () => {
    expect(csrfHeaders('GET')).toEqual({})
  })
})
