import { defineStore } from 'pinia'
import * as api from '../api/collaboration'
import type { Invitation, Notification, Space, SpaceDetails, TaskChange, TaskComment, TaskDetails } from '../api/collaboration'

export const useCollaborationStore = defineStore('collaboration', {
  state: () => ({
    spaces: [] as Space[], current: null as SpaceDetails | null, tasks: [] as TaskDetails[],
    selectedTask: null as TaskDetails | null, invitations: [] as Invitation[], notifications: [] as Notification[],
    unreadCount: 0, comments: [] as TaskComment[], changes: [] as TaskChange[], loading: false, error: '',
  }),
  actions: {
    async load() { await this.run(async () => { this.spaces = await api.listSpaces(); this.invitations = await api.listInvitations(); const n = await api.listNotifications(); this.notifications = n.items; this.unreadCount = n.unreadCount }) },
    async createSpace(input: Parameters<typeof api.createSpace>[0]) { await this.run(async () => { const space = await api.createSpace(input); await this.openSpace(space.id) }) },
    async openSpace(id: string) { await this.run(async () => { this.current = await api.getSpace(id); this.tasks = await api.listTasks(id); this.spaces = await api.listSpaces(); this.selectedTask = null }) },
    async updateSpace(input: Parameters<typeof api.updateSpace>[1]) { if (!this.current) return; await this.run(async () => { await api.updateSpace(this.current!.space, input); await this.openSpace(this.current!.space.id) }) },
    async dissolve() { if (!this.current) return; await this.run(async () => { await api.dissolveSpace(this.current!.space); this.current = null; this.tasks = []; this.spaces = await api.listSpaces() }) },
    async invite(input: Parameters<typeof api.inviteMember>[1]) { if (!this.current) return; await this.run(async () => { await api.inviteMember(this.current!.space.id, input) }) },
    async removeMember(userId: string) { if (!this.current) return; await this.run(async () => { await api.removeMember(this.current!.space.id, userId); this.current = await api.getSpace(this.current!.space.id) }) },
    async respond(id: string, accept: boolean) { await this.run(async () => { await api.respondInvitation(id, accept); this.invitations = await api.listInvitations(); this.spaces = await api.listSpaces() }) },
    async createTask(input: Omit<Parameters<typeof api.createTask>[0], 'spaceId'>) { if (!this.current) return; await this.run(async () => { const task = await api.createTask({ ...input, spaceId: this.current!.space.id }); await this.openTask(task.task.id); this.tasks = await api.listTasks(this.current!.space.id) }) },
    async openTask(id: string) { await this.run(async () => { this.selectedTask = await api.getTask(id); this.comments = await api.listComments(id); this.changes = await api.listChanges(id) }) },
    async updateTask(input: Parameters<typeof api.updateTask>[1]) { if (!this.selectedTask) return; await this.run(async () => { this.selectedTask = await api.updateTask(this.selectedTask!.task, input); this.tasks = await api.listTasks(this.selectedTask!.task.spaceId) }) },
    async deleteTask() { if (!this.selectedTask) return; const spaceId = this.selectedTask.task.spaceId; await this.run(async () => { await api.deleteTask(this.selectedTask!.task); this.selectedTask = null; this.tasks = await api.listTasks(spaceId) }) },
    async replaceExecutors(ids: string[], reason: string) { if (!this.selectedTask) return; await this.run(async () => { this.selectedTask = await api.replaceExecutors(this.selectedTask!.task, ids, reason); this.changes = await api.listChanges(this.selectedTask!.task.id) }) },
    async updateStatus(status: api.ExecutionStatus) { if (!this.selectedTask) return; await this.run(async () => { this.selectedTask = await api.updateOwnStatus(this.selectedTask!.task, status); this.tasks = await api.listTasks(this.selectedTask!.task.spaceId) }) },
    async addComment(content: string) { if (!this.selectedTask) return; await this.run(async () => { await api.addComment(this.selectedTask!.task.id, content); this.comments = await api.listComments(this.selectedTask!.task.id) }) },
    async readNotification(id: string) { await this.run(async () => { await api.markNotificationRead(id); const n = await api.listNotifications(); this.notifications = n.items; this.unreadCount = n.unreadCount }) },
    async run(action: () => Promise<void>) { this.loading = true; this.error = ''; try { await action() } catch (error) { this.error = error instanceof Error ? error.message : '协作请求失败'; throw error } finally { this.loading = false } },
  },
})
