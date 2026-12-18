import { defineStore } from 'pinia'
import { getTask, updateOwnStatus } from '../api/collaboration'
import * as api from '../api/privateTasks'
import type { ExecutionStatus } from '../api/collaboration'
import type { MyTask } from '../api/privateTasks'

export const usePrivateTasksStore = defineStore('privateTasks', {
  state: () => ({
    items: [] as MyTask[],
    query: null as api.TaskQuery | null,
    pageInfo: null as api.TaskPage | null,
    revision: 0,
    filters: { keyword: '', status: '' as ExecutionStatus | '', dueFrom: '', dueTo: '' },
    loading: false,
    error: '',
  }),
  getters: {
    privateCount: (state) => state.items.filter((item) => item.source === 'PRIVATE').length,
    sharedCount: (state) => state.items.filter((item) => item.source === 'SHARED').length,
    completedCount: (state) => state.items.filter((item) => item.status === 'COMPLETED').length,
  },
  actions: {
    resetPage(query: api.TaskQuery) {
      // Replace the query immediately so an in-flight response cannot restore the previous filter.
      this.query = query
      this.pageInfo = null
      this.items = []
      this.error = ''
    },
    async fetchPage(poll = false) {
      const request = ++this.revision
      const query = this.query
      if (!query) {
        this.items = await api.listMyTasks()
        return
      }
      const result = await api.taskPage(query, poll)
      if (request !== this.revision || this.query !== query) return
      this.items = result.items
      this.pageInfo = result
      query.page = result.page
    },
    async load() {
      await this.run(() => this.fetchPage())
    },
    async refreshAfterSave() {
      try {
        await this.fetchPage()
      } catch {
        this.error = '操作已保存，但列表未能更新。请刷新页面，无需再次提交。'
      }
    },
    async create(input: Parameters<typeof api.createPrivateTask>[0], submit?: Parameters<typeof api.createPrivateTask>[1]) {
      await this.run(async () => {
        await api.createPrivateTask(input, submit)
        await this.refreshAfterSave()
      })
    },
    async update(task: MyTask, input: Parameters<typeof api.updatePrivateTask>[1]) {
      await this.run(async () => {
        await api.updatePrivateTask(task, input)
        await this.refreshAfterSave()
      })
    },
    async progress(task: MyTask, value: api.ProgressChange) {
      await this.run(async () => {
        await api.updatePrivateProgress(task, value)
        await this.refreshAfterSave()
      })
    },
    async sharedProgress(task: MyTask, status: ExecutionStatus | api.ProgressChange, userId: string) {
      await this.run(async () => {
        if (task.personalVersion != null && task.version != null) {
          await updateOwnStatus({ id: task.id, version: task.version } as import('../api/collaboration').SharedTask, status, task.personalVersion)
          await this.refreshAfterSave()
          return
        }
        const current = await getTask(task.id)
        const mine = current.executors.find((e) => e.userId === userId)
        if (!mine || mine.status !== task.status || mine.progressPercent != task.progressPercent ||
            (task.version != null && current.task.version !== task.version))
          throw new Error('分工或进度已变化，请重新加载后再操作。')
        await updateOwnStatus(current.task, status)
        await this.refreshAfterSave()
      })
    },
    async remove(task: MyTask) {
      await this.run(async () => {
        await api.deletePrivateTask(task)
        await this.refreshAfterSave()
      })
    },
    async run(action: () => Promise<void>) {
      this.loading = true
      this.error = ''
      try {
        await action()
      } catch (error) {
        this.error = error instanceof Error ? error.message : '事项请求失败'
        throw error
      } finally {
        this.loading = false
      }
    },
  },
})
