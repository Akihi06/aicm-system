import { defineStore } from 'pinia'
import * as api from '../api/privateTasks'
import type { ExecutionStatus } from '../api/collaboration'
import type { MyTask } from '../api/privateTasks'

export const usePrivateTasksStore = defineStore('privateTasks', {
  state: () => ({ items: [] as MyTask[], filters: { keyword: '', status: '' as ExecutionStatus | '', dueFrom: '', dueTo: '' }, loading: false, error: '' }),
  getters: {
    privateCount: state => state.items.filter(item => item.source === 'PRIVATE').length,
    sharedCount: state => state.items.filter(item => item.source === 'SHARED').length,
    completedCount: state => state.items.filter(item => item.status === 'COMPLETED').length,
  },
  actions: {
    async load() { await this.run(async () => { this.items = await api.listMyTasks(this.filters) }) },
    async create(input: Parameters<typeof api.createPrivateTask>[0]) { await this.run(async () => { await api.createPrivateTask(input); this.items = await api.listMyTasks(this.filters) }) },
    async update(task: MyTask, input: Parameters<typeof api.updatePrivateTask>[1]) { await this.run(async () => { await api.updatePrivateTask(task, input); this.items = await api.listMyTasks(this.filters) }) },
    async progress(task: MyTask, value: number) { await this.run(async () => { await api.updatePrivateProgress(task, value); this.items = await api.listMyTasks(this.filters) }) },
    async remove(task: MyTask) { await this.run(async () => { await api.deletePrivateTask(task); this.items = await api.listMyTasks(this.filters) }) },
    async run(action: () => Promise<void>) { this.loading = true; this.error = ''; try { await action() } catch (error) { this.error = error instanceof Error ? error.message : '事项请求失败'; throw error } finally { this.loading = false } },
  },
})
