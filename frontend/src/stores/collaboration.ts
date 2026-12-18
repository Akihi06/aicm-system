import { defineStore } from 'pinia'
import * as api from '../api/collaboration'
import type {
  Invitation,
  Notification,
  Space,
  SpaceDetails,
  TaskChange,
  TaskComment,
  TaskDetails,
} from '../api/collaboration'

export const useCollaborationStore = defineStore('collaboration', {
  state: () => ({
    spaces: [] as Space[],
    current: null as SpaceDetails | null,
    tasks: [] as TaskDetails[],
    selectedTask: null as TaskDetails | null,
    invitations: [] as Invitation[],
    notifications: [] as Notification[],
    unreadCount: 0,
    comments: [] as TaskComment[],
    changes: [] as TaskChange[],
    loading: false,
    error: '',
  }),
  actions: {
    async refreshAfterSave(action: () => Promise<void>) {
      try {
        await action()
      } catch {
        this.error = '操作已保存，部分信息未能刷新，请重新打开页面，无需重复提交。'
      }
    },
    async reflectTask(task: TaskDetails) {
      this.selectedTask = task
      this.tasks = this.tasks.map((t) => (t.task.id === task.task.id ? task : t))
      await this.refreshAfterSave(async () => {
        this.changes = await api.listChanges(task.task.id)
      })
    },
    async load() {
      await this.run(async () => {
        this.spaces = await api.listSpaces()
        this.invitations = await api.listInvitations()
        const n = await api.listNotifications()
        this.notifications = n.items
        this.unreadCount = n.unreadCount
      })
    },
    async createSpace(input: Parameters<typeof api.createSpace>[0]) {
      await this.run(async () => {
        const space = await api.createSpace(input)
        this.spaces.unshift(space)
        await this.refreshAfterSave(() => this.openSpace(space.id))
      })
    },
    async openSpace(id: string) {
      await this.run(async () => {
        const [current, tasks, spaces] = await Promise.all([
          api.getSpace(id),
          api.listTasks(id),
          api.listSpaces(),
        ])
        this.current = current
        this.tasks = tasks
        this.spaces = spaces
        this.selectedTask = null
      })
    },
    async updateSpace(input: Parameters<typeof api.updateSpace>[1]) {
      if (!this.current) return
      await this.run(async () => {
        const saved = await api.updateSpace(this.current!.space, input)
        this.current!.space = saved
        this.spaces = this.spaces.map((s) => (s.id === saved.id ? saved : s))
      })
    },
    async dissolve(impact: api.Impact) {
      if (!this.current) return
      await this.run(async () => {
        await api.dissolveSpace(this.current!.space, impact)
        this.spaces = this.spaces.filter((s) => s.id !== this.current!.space.id)
        this.current = null
        this.tasks = []
      })
    },
    async invite(input: Parameters<typeof api.inviteMember>[1]) {
      if (!this.current) return
      await this.run(async () => {
        await api.inviteMember(this.current!.space.id, input)
      })
    },
    async removeMember(userId: string) {
      if (!this.current) return
      await this.run(async () => {
        await api.removeMember(this.current!.space.id, userId)
        await this.refreshAfterSave(() => this.openSpace(this.current!.space.id))
      })
    },
    async respond(id: string, accept: boolean) {
      await this.run(async () => {
        await api.respondInvitation(id, accept)
        this.invitations = this.invitations.filter((i) => i.id !== id)
      })
    },
    async createTask(input: Omit<Parameters<typeof api.createTask>[0], 'spaceId'>) {
      if (!this.current) return
      await this.run(async () => {
        const task = await api.createTask({ ...input, spaceId: this.current!.space.id })
        this.tasks.unshift(task)
        this.comments = []
        this.changes = []
        await this.reflectTask(task)
      })
    },
    async openTask(id: string) {
      await this.run(async () => {
        const [selected, comments, changes] = await Promise.all([
          api.getTask(id),
          api.listComments(id),
          api.listChanges(id),
        ])
        this.selectedTask = selected
        this.tasks = this.tasks.map((t) => (t.task.id === id ? selected : t))
        this.comments = comments
        this.changes = changes
      })
    },
    async updateTask(input: Parameters<typeof api.updateTask>[1]) {
      if (!this.selectedTask) return
      await this.run(async () => {
        await this.reflectTask(await api.updateTask(this.selectedTask!.task, input))
      })
    },
    async deleteTask() {
      if (!this.selectedTask) return
      const id = this.selectedTask.task.id
      await this.run(async () => {
        await api.deleteTask(this.selectedTask!.task)
        this.selectedTask = null
        this.tasks = this.tasks.filter((t) => t.task.id !== id)
      })
    },
    async replaceExecutors(ids: string[], reason: string, mode: api.ExecutionMode, workloads?:Record<string,number>) {
      if (!this.selectedTask) return
      await this.run(async () => {
        await this.reflectTask(await api.replaceExecutors(this.selectedTask!.task, ids, reason, mode, workloads))
      })
    },
    async updateStatus(status: api.Progress, personalVersion?: number) {
      if (!this.selectedTask) return
      await this.run(async () => {
        await this.reflectTask(await api.updateOwnStatus(this.selectedTask!.task, status, personalVersion))
      })
    },
    async addComment(content: string, replyTo?: string) {
      if (!this.selectedTask) return
      await this.run(async () => {
        this.comments.push(await api.addComment(this.selectedTask!.task.id, content, replyTo))
      })
    },
    async readNotification(id: string) {
      await this.run(async () => {
        await api.markNotificationRead(id)
        const n = await api.listNotifications()
        this.notifications = n.items
        this.unreadCount = n.unreadCount
      })
    },
    async run(action: () => Promise<void>) {
      this.loading = true
      this.error = ''
      try {
        await action()
      } catch (error) {
        this.error = error instanceof Error ? error.message : '协作请求失败'
        throw error
      } finally {
        this.loading = false
      }
    },
  },
})
