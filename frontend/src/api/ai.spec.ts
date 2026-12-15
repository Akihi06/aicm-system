import { afterEach, describe, expect, it, vi } from 'vitest'
import { cancelInference, AiSessionExpired, extractText, suggestUpdateImage } from './ai'

describe('AI API', () => {
  it('uses the same job id for recognition and cancellation without putting the text in the URL', async () => {
    const mock = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ data: true }) })
    vi.stubGlobal('fetch', mock)
    const id = '5a7847e6-a0db-44ef-b509-68e9f76ee5b8'
    await extractText('明天交作业', undefined, id)
    await cancelInference(id)
    expect(mock.mock.calls[0][0]).toBe('/api/v1/ai/extract/text')
    expect(mock.mock.calls[0][1].headers['X-AI-Request']).toBe(id)
    expect(mock.mock.calls[1][0]).toBe('/api/v1/ai/requests/' + id)
    expect(mock.mock.calls[1][1].method).toBe('DELETE')
  })

  afterEach(() => vi.unstubAllGlobals())

  it('does not replay an AI write after the session expires', async () => {
    const request = vi.fn().mockResolvedValue({ ok: false, status: 401 })
    vi.stubGlobal('fetch', request)
    await expect(extractText('今天交报告')).rejects.toBeInstanceOf(AiSessionExpired)
    expect(request).toHaveBeenCalledTimes(1)
  })

  it('submits an image when updating an existing task', async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: () => Promise.resolve({ data: { inputId: 'i1', success: false }, traceId: 't1' }),
    })
    vi.stubGlobal('fetch', fetchMock)
    const image = new File(['notice'], 'notice.png', { type: 'image/png' })

    await suggestUpdateImage({ targetType: 'PRIVATE', targetTaskId: 'task-1', image })

    expect(fetchMock).toHaveBeenCalledWith('/api/v1/ai/suggestions/image', expect.objectContaining({
      method: 'POST',
      body: expect.any(FormData),
    }))
  })
})
