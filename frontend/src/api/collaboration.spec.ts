import { afterEach, describe, expect, it, vi } from 'vitest'
import { reminderSettings, createSpace, updateOwnStatus, type SharedTask } from './collaboration'

describe('collaboration API', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('uses an idempotency key when creating a space', async () => {
    vi.stubGlobal('crypto', { randomUUID: () => '11111111-1111-1111-1111-111111111111' })
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, status: 201, json: () => Promise.resolve({ data: { id: 's1', name: '课程项目', version: 0 }, traceId: 't1' }) })
    vi.stubGlobal('fetch', fetchMock)
    await createSpace({ name: '课程项目' })
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/spaces', expect.objectContaining({ method: 'POST', headers: expect.objectContaining({ 'Idempotency-Key': '11111111-1111-1111-1111-111111111111' }) }))
  })

  it.each([true, false])('persists the email detail choice %s', async (details) => {
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, status: 204 })
    vi.stubGlobal('fetch', fetchMock)
    await reminderSettings({ hours: 24, email: true, verified: true, mailAvailable: true, details })
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/notifications/settings', expect.objectContaining({
      method: 'PUT', body: JSON.stringify({hours:24,email:true,details}),
    }))
  })

  it('distinguishes numeric progress and cancellation of completion', async () => {
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, status: 204 })
    vi.stubGlobal('fetch', fetchMock)
    const task = { id: 't', version: 5 } as SharedTask
    await updateOwnStatus(task, 0)
    await updateOwnStatus(task, 'RESTORE')
    expect(fetchMock.mock.calls.map(([, init]) => JSON.parse(init.body)))
      .toEqual([{ progressPercent: 0 }, { restore: true }])
  })

  it('sends the task version when an executor changes status', async () => {
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, status: 200, json: () => Promise.resolve({ data: { task: { id: 't1' }, executors: [] }, traceId: 't1' }) })
    vi.stubGlobal('fetch', fetchMock)
    await updateOwnStatus({ id: 't1', creatorId: 'u1', spaceId: 's1', title: '任务', executionMode: 'SINGLE', overallStatus: 'NOT_STARTED', version: 3, createdAt: '', updatedAt: '' }, 'COMPLETED')
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/tasks/t1/execution-status', expect.objectContaining({ headers: expect.objectContaining({ 'If-Match': '3' }) }))
  })
})
