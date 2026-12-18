import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import * as shared from '../api/collaboration'
import * as privateApi from '../api/privateTasks'
import { usePrivateTasksStore } from './privateTasks'
import { useCollaborationStore } from './collaboration'

vi.mock('../api/collaboration')
vi.mock('../api/privateTasks')

describe('task writes', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.resetAllMocks()
  })

  it('clears stale rows and totals before the debounced filter request starts', async () => {
    const store = usePrivateTasksStore()
    const query = { page: 1, size: 20, view: 'pending', source: '', sort: 'due', stars: [] }
    const pending: privateApi.TaskPage = {
      page: 1, counts: { all: 32, pending: 30, done: 2 }, total: 30,
      items: [{ id: '1', title: '报告', status: 'NOT_STARTED', source: 'PRIVATE',
        createdAt: '', deadlineState: 'NO_DEADLINE' }],
    }
    store.resetPage(query)
    vi.mocked(privateApi.taskPage).mockResolvedValueOnce(pending)
    await store.load()
    expect(store.pageInfo?.total).toBe(30)
    let resolve!: (page: privateApi.TaskPage) => void
    vi.mocked(privateApi.taskPage).mockReturnValueOnce(new Promise(done => { resolve = done }))
    const late = store.fetchPage(true)
    store.resetPage({ ...query, view: 'all' })
    expect(store.pageInfo).toBeNull()
    expect(store.items).toEqual([])
    resolve(pending)
    await late
    expect(store.pageInfo).toBeNull()
    expect(store.items).toEqual([])
    vi.mocked(privateApi.taskPage).mockResolvedValueOnce({ ...pending, total: 32 })
    await store.load()
    expect(store.pageInfo?.total).toBe(32)
    expect(store.items).toHaveLength(1)
  })

  it('ignores a late response from an earlier search', async () => {
    const store = usePrivateTasksStore()
    const query = { page: 1, size: 20, view: 'all', source: '', sort: 'due', stars: [] }
    const result = { items: [], page: 1, counts: { all: 27 }, total: 27 }
    store.query = query
    let resolve!: (page: privateApi.TaskPage) => void
    vi.mocked(privateApi.taskPage).mockReturnValueOnce(new Promise(done => { resolve = done }))
      .mockResolvedValueOnce({ ...result, total: 1 })
    const pending = store.fetchPage(true)
    store.query = { ...query, keyword: '会议' }
    await store.fetchPage()
    resolve(result)
    await pending
    expect(store.pageInfo?.total).toBe(1)
    expect(store.pageInfo?.counts.all).toBe(27)
  })

  it('distinguishes a failed refresh from a failed private task save', async () => {
    const store = usePrivateTasksStore()
    vi.mocked(privateApi.listMyTasks).mockRejectedValueOnce(new Error('offline'))
    await store.create({ title: '会议记录' })
    expect(store.error).toContain('已保存')
    expect(privateApi.createPrivateTask).toHaveBeenCalledTimes(1)
    vi.mocked(privateApi.createPrivateTask).mockRejectedValueOnce(new Error('保存失败'))
    await expect(store.create({ title: '报告' })).rejects.toThrow('保存失败')
    expect(store.error).toBe('保存失败')
  })

  it('keeps the created shared task when the change log is temporarily unavailable', async () => {
    const store = useCollaborationStore()
    store.current = { space: { id: 'space' }, members: [] } as unknown as shared.SpaceDetails
    const task = { task: { id: 't1', title: '交接' }, executors: [] } as unknown as shared.TaskDetails
    vi.mocked(shared.createTask).mockResolvedValueOnce(task)
    vi.mocked(shared.listChanges).mockRejectedValueOnce(new Error('offline'))
    await store.createTask({ title: '交接', executionMode: 'SINGLE', executorIds: ['alice'] })
    expect(store.error).toContain('已保存')
    expect(store.tasks).toEqual([task])
    expect(store.selectedTask?.task.id).toBe('t1')
    expect(shared.createTask).toHaveBeenCalledTimes(1)
    expect(shared.getTask).not.toHaveBeenCalled()
  })

  it('refuses to overwrite a newer personal execution status', async () => {
    const store = usePrivateTasksStore()
    const item = { id: 't1', status: 'NOT_STARTED' } as privateApi.MyTask
    vi.mocked(shared.getTask).mockResolvedValueOnce({
      executors: [{ userId: 'alice', status: 'IN_PROGRESS' }],
    } as shared.TaskDetails)
    await expect(store.sharedProgress(item, 'COMPLETED', 'alice')).rejects.toThrow('进度已变化')
    expect(shared.updateOwnStatus).not.toHaveBeenCalled()
  })
})
