<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useAccountStore } from '../stores/account'
import { useCollaborationStore } from '../stores/collaboration'
import type { ExecutionMode, ExecutionStatus } from '../api/collaboration'

const account = useAccountStore()
const collaboration = useCollaborationStore()
const spaceForm = reactive({ name: '', description: '' })
const inviteForm = reactive({ inviteeAccount: '', message: '' })
const taskForm = reactive({ title: '', requirement: '', dueAt: '', executionMode: 'SINGLE' as ExecutionMode, executorIds: [] as string[] })
const editTaskForm = reactive({ title: '', requirement: '', dueAt: '' })
const executorReason = ref('重新分配执行人员')
const replacementExecutors = ref<string[]>([])
const comment = ref('')
const showSpaceForm = ref(false)
const showInviteForm = ref(false)
const showTaskForm = ref(false)
const showTaskEditor = ref(false)
const sideTab = ref<'members' | 'updates'>('members')

const isAdmin = computed(() => collaboration.current?.members.some(member => member.userId === account.account?.id && member.role === 'SPACE_ADMIN'))
const activeSpaceId = computed(() => collaboration.current?.space.id)
const statusLabels: Record<ExecutionStatus, string> = { NOT_STARTED: '未开始', IN_PROGRESS: '进行中', COMPLETED: '已完成' }

onMounted(async () => {
  await account.restore()
  if (!account.account) return
  await collaboration.load()
  if (!collaboration.current && collaboration.spaces[0]) await collaboration.openSpace(collaboration.spaces[0].id)
})

async function createSpace() {
  await collaboration.createSpace(spaceForm)
  spaceForm.name = ''
  spaceForm.description = ''
  showSpaceForm.value = false
}

async function inviteMember() {
  await collaboration.invite(inviteForm)
  inviteForm.inviteeAccount = ''
  inviteForm.message = ''
  showInviteForm.value = false
}

async function openTask(id: string) {
  await collaboration.openTask(id)
  const task = collaboration.selectedTask!.task
  editTaskForm.title = task.title
  editTaskForm.requirement = task.requirement || ''
  editTaskForm.dueAt = task.dueAt?.slice(0, 16) || ''
  replacementExecutors.value = collaboration.selectedTask!.executors.map(executor => executor.userId)
  showTaskEditor.value = false
}

async function createTask() {
  await collaboration.createTask({ ...taskForm, dueAt: taskForm.dueAt ? new Date(taskForm.dueAt).toISOString() : undefined })
  taskForm.title = ''
  taskForm.requirement = ''
  taskForm.dueAt = ''
  taskForm.executorIds = []
  showTaskForm.value = false
}

async function saveTask() {
  await collaboration.updateTask({ title: editTaskForm.title, requirement: editTaskForm.requirement, dueAt: editTaskForm.dueAt ? new Date(editTaskForm.dueAt).toISOString() : undefined, clearDueAt: !editTaskForm.dueAt })
  showTaskEditor.value = false
}

async function addComment() {
  if (!comment.value.trim()) return
  await collaboration.addComment(comment.value)
  comment.value = ''
}

async function removeMember(id: string) {
  if (confirm('移除后该成员立即失去空间访问权限，确定继续？')) await collaboration.removeMember(id)
}

async function renameSpace() {
  const name = window.prompt('新空间名称', collaboration.current?.space.name)
  if (name) await collaboration.updateSpace({ name })
}

async function dissolveSpace() {
  if (window.confirm('解散后普通协作数据将被清除，确定继续？')) await collaboration.dissolve()
}

async function deleteTask() {
  if (window.confirm('确定删除该事项？')) await collaboration.deleteTask()
}
</script>

<template>
  <main class="workspace-shell">
    <header class="workspace-topbar">
      <RouterLink class="workspace-brand" to="/">AICM</RouterLink>
      <nav class="product-nav"><RouterLink to="/tasks">我的事项</RouterLink><RouterLink class="active" to="/collaboration">共享协作</RouterLink><RouterLink to="/ai">AI 助手</RouterLink><RouterLink to="/governance">举报与申诉</RouterLink></nav>
      <div class="workspace-account">
        <span v-if="account.account">{{ account.account.username }}</span>
        <button v-if="account.account" class="ghost-button" type="button" @click="account.logout">退出</button>
      </div>
    </header>

    <p v-if="collaboration.error" class="workspace-alert" role="alert">{{ collaboration.error }}</p>

    <section v-if="!account.account" class="workspace-login-state">
      <div><span class="empty-icon">↗</span><h1>登录后开始协作</h1><p>查看共享空间、接受邀请并更新事项进度。</p><RouterLink class="primary-link" to="/account">前往登录</RouterLink></div>
    </section>

    <div v-else class="workspace-layout">
      <aside class="space-sidebar">
        <div class="sidebar-heading"><div><span class="section-label">工作区</span><h1>我的空间</h1></div><button class="icon-button" type="button" title="创建空间" @click="showSpaceForm = true">＋</button></div>

        <div v-if="collaboration.invitations.length" class="invitation-panel">
          <strong>待处理邀请</strong>
          <article v-for="invitation in collaboration.invitations" :key="invitation.id">
            <span>{{ invitation.spaceName }}</span>
            <p>{{ invitation.message || '邀请你加入共享空间' }}</p>
            <div><button type="button" @click="collaboration.respond(invitation.id, true)">接受</button><button class="ghost-button" type="button" @click="collaboration.respond(invitation.id, false)">拒绝</button></div>
          </article>
        </div>

        <div class="space-list" aria-label="共享空间列表">
          <button v-for="space in collaboration.spaces" :key="space.id" type="button" :class="{ active: activeSpaceId === space.id }" @click="collaboration.openSpace(space.id)">
            <span class="space-avatar">{{ space.name.slice(0, 1) }}</span>
            <span><strong>{{ space.name }}</strong><small>{{ space.description || '共享协作空间' }}</small></span>
          </button>
          <div v-if="!collaboration.spaces.length" class="sidebar-empty"><p>还没有共享空间</p><button type="button" @click="showSpaceForm = true">创建第一个空间</button></div>
        </div>

        <div class="sidebar-footer"><RouterLink to="/">← 返回首页</RouterLink></div>
      </aside>

      <section class="workspace-main">
        <div v-if="!collaboration.current" class="workspace-empty"><span class="empty-icon">＋</span><h2>选择或创建一个空间</h2><p>事项、成员和协作记录都会集中显示在这里。</p><button type="button" @click="showSpaceForm = true">创建空间</button></div>

        <template v-else>
          <header class="space-header">
            <div><div class="space-title-line"><h2>{{ collaboration.current.space.name }}</h2><span v-if="isAdmin" class="role-badge">空间管理员</span><span v-else class="role-badge member">成员</span></div><p>{{ collaboration.current.space.description || '暂无空间说明' }}</p></div>
            <div v-if="isAdmin" class="space-actions"><button class="ghost-button" type="button" @click="renameSpace">编辑空间</button><button class="more-button" type="button" title="解散空间" @click="dissolveSpace">•••</button></div>
          </header>

          <div class="task-toolbar">
            <div><span class="section-label">共享事项</span><h3>{{ collaboration.tasks.length }} 个事项</h3></div>
            <button v-if="isAdmin" class="primary-button" type="button" @click="showTaskForm = true">＋ 新建事项</button>
          </div>

          <div v-if="!collaboration.tasks.length" class="task-empty"><div class="empty-illustration">✓</div><h3>还没有共享事项</h3><p>{{ isAdmin ? '创建第一个事项，明确负责人和截止时间。' : '空间管理员创建事项后会显示在这里。' }}</p><button v-if="isAdmin" type="button" @click="showTaskForm = true">创建事项</button></div>

          <div v-else class="task-grid">
            <button v-for="item in collaboration.tasks" :key="item.task.id" type="button" class="task-card" :class="{ selected: collaboration.selectedTask?.task.id === item.task.id }" @click="openTask(item.task.id)">
              <span class="task-status" :class="item.task.overallStatus.toLowerCase()">{{ statusLabels[item.task.overallStatus] }}</span>
              <strong>{{ item.task.title }}</strong>
              <p>{{ item.task.requirement || '暂无事项说明' }}</p>
              <footer><span>{{ item.executors.map(executor => executor.username).join('、') || '未分配' }}</span><span v-if="item.deadlineDisplayState === 'OVERDUE'" class="deadline overdue">已逾期</span><span v-else-if="item.deadlineDisplayState === 'DUE_SOON'" class="deadline due-soon">即将到期</span></footer>
            </button>
          </div>

          <article v-if="collaboration.selectedTask" class="task-detail-card">
            <header><div><span class="section-label">事项详情</span><h3>{{ collaboration.selectedTask.task.title }}</h3></div><div><button v-if="isAdmin" class="ghost-button" type="button" @click="showTaskEditor = !showTaskEditor">{{ showTaskEditor ? '收起编辑' : '编辑事项' }}</button><button v-if="isAdmin" class="danger-text" type="button" @click="deleteTask">删除</button></div></header>
            <p class="task-requirement">{{ collaboration.selectedTask.task.requirement || '暂无要求' }}</p>
            <div class="executor-list"><div v-for="executor in collaboration.selectedTask.executors" :key="executor.userId"><span class="member-avatar">{{ executor.username.slice(0, 1).toUpperCase() }}</span><span><strong>{{ executor.username }}</strong><small>{{ statusLabels[executor.status] }}</small></span></div></div>
            <div v-if="collaboration.selectedTask.executors.some(executor => executor.userId === account.account?.id)" class="status-actions"><span>更新我的进度</span><button v-for="status in ['NOT_STARTED', 'IN_PROGRESS', 'COMPLETED'] as ExecutionStatus[]" :key="status" type="button" :class="{ active: collaboration.selectedTask.executors.find(executor => executor.userId === account.account?.id)?.status === status }" @click="collaboration.updateStatus(status)">{{ statusLabels[status] }}</button></div>

            <form v-if="isAdmin && showTaskEditor" class="editor-panel" @submit.prevent="saveTask">
              <label>标题<input v-model.trim="editTaskForm.title" required maxlength="100"></label><label>要求<textarea v-model.trim="editTaskForm.requirement" maxlength="2000" /></label><label>截止时间<input v-model="editTaskForm.dueAt" type="datetime-local"></label><button class="primary-button">保存修改</button>
              <fieldset><legend>调整执行人员</legend><label v-for="member in collaboration.current?.members" :key="member.id" class="check-row"><input v-model="replacementExecutors" type="checkbox" :value="member.userId">{{ member.username }}</label></fieldset><label>调整原因<input v-model.trim="executorReason" required maxlength="300"></label><button type="button" class="ghost-button" @click="collaboration.replaceExecutors(replacementExecutors, executorReason)">保存分工</button>
            </form>

            <section class="comments-section"><h4>评论与进度说明</h4><form @submit.prevent="addComment"><input v-model="comment" required maxlength="2000" placeholder="补充说明或同步进展…"><button>发表</button></form><div v-if="!collaboration.comments.length" class="quiet-empty">暂无评论</div><article v-for="item in collaboration.comments" :key="item.id"><span class="member-avatar">{{ item.authorUsername.slice(0, 1).toUpperCase() }}</span><div><strong>{{ item.authorUsername }}</strong><p>{{ item.content }}</p></div></article></section>
          </article>
        </template>
      </section>

      <aside class="context-panel">
        <div class="context-tabs"><button type="button" :class="{ active: sideTab === 'members' }" @click="sideTab = 'members'">成员</button><button type="button" :class="{ active: sideTab === 'updates' }" @click="sideTab = 'updates'">动态<span v-if="collaboration.unreadCount">{{ collaboration.unreadCount }}</span></button></div>
        <template v-if="sideTab === 'members'">
          <div class="context-heading"><span>{{ collaboration.current?.members.length || 0 }} 位成员</span><button v-if="isAdmin" class="icon-button" type="button" title="邀请成员" @click="showInviteForm = true">＋</button></div>
          <div class="member-list"><article v-for="member in collaboration.current?.members" :key="member.id"><span class="member-avatar">{{ member.username.slice(0, 1).toUpperCase() }}</span><div><strong>{{ member.username }}</strong><small>{{ member.role === 'SPACE_ADMIN' ? '空间管理员' : '成员' }}</small></div><button v-if="isAdmin && member.role === 'MEMBER'" class="more-button" type="button" title="移除成员" @click="removeMember(member.userId)">×</button></article><p v-if="!collaboration.current" class="quiet-empty">选择空间后查看成员</p></div>
        </template>
        <template v-else>
          <div class="notification-list"><button v-for="notification in collaboration.notifications" :key="notification.id" type="button" :class="{ unread: notification.state === 'UNREAD' }" @click="collaboration.readNotification(notification.id)"><span class="notification-dot"></span><span><strong>{{ notification.state === 'UNREAD' ? '新协作通知' : '协作通知' }}</strong><small>{{ new Date(notification.createdAt).toLocaleString() }}</small></span></button><p v-if="!collaboration.notifications.length" class="quiet-empty">暂无协作动态</p></div>
        </template>
      </aside>
    </div>

    <div v-if="showSpaceForm" class="modal-backdrop" @click.self="showSpaceForm = false"><section class="workspace-modal" role="dialog" aria-modal="true" aria-labelledby="space-dialog-title"><header><div><span class="section-label">新建</span><h2 id="space-dialog-title">创建共享空间</h2></div><button class="icon-button" type="button" @click="showSpaceForm = false">×</button></header><form @submit.prevent="createSpace"><label>空间名称<input v-model.trim="spaceForm.name" required maxlength="100" placeholder="例如：课程项目组"></label><label>空间说明<textarea v-model.trim="spaceForm.description" maxlength="1000" placeholder="简单说明这个空间的协作目标"></textarea></label><footer><button class="ghost-button" type="button" @click="showSpaceForm = false">取消</button><button class="primary-button" :disabled="collaboration.loading">创建空间</button></footer></form></section></div>

    <div v-if="showInviteForm" class="modal-backdrop" @click.self="showInviteForm = false"><section class="workspace-modal" role="dialog" aria-modal="true" aria-labelledby="invite-dialog-title"><header><div><span class="section-label">成员</span><h2 id="invite-dialog-title">邀请加入空间</h2></div><button class="icon-button" type="button" @click="showInviteForm = false">×</button></header><form @submit.prevent="inviteMember"><label>成员账号<input v-model.trim="inviteForm.inviteeAccount" required maxlength="32" placeholder="输入对方的系统账号"></label><label>邀请说明<textarea v-model.trim="inviteForm.message" maxlength="200" placeholder="告诉对方为什么邀请他加入"></textarea></label><footer><button class="ghost-button" type="button" @click="showInviteForm = false">取消</button><button class="primary-button" :disabled="collaboration.loading">发送邀请</button></footer></form></section></div>

    <div v-if="showTaskForm" class="modal-backdrop" @click.self="showTaskForm = false"><section class="workspace-modal wide" role="dialog" aria-modal="true" aria-labelledby="task-dialog-title"><header><div><span class="section-label">事项</span><h2 id="task-dialog-title">创建共享事项</h2></div><button class="icon-button" type="button" @click="showTaskForm = false">×</button></header><form @submit.prevent="createTask"><label>标题<input v-model.trim="taskForm.title" required maxlength="100" placeholder="明确描述需要完成的事项"></label><label>要求<textarea v-model.trim="taskForm.requirement" maxlength="2000" placeholder="补充交付要求或注意事项"></textarea></label><div class="form-grid"><label>截止时间<input v-model="taskForm.dueAt" type="datetime-local"></label><label>执行方式<select v-model="taskForm.executionMode"><option value="SINGLE">一人负责</option><option value="MULTI">多人分别完成</option></select></label></div><fieldset><legend>执行人员</legend><div class="assignee-grid"><label v-for="member in collaboration.current?.members" :key="member.id"><input v-model="taskForm.executorIds" type="checkbox" :value="member.userId"><span class="member-avatar">{{ member.username.slice(0, 1).toUpperCase() }}</span>{{ member.username }}</label></div></fieldset><footer><button class="ghost-button" type="button" @click="showTaskForm = false">取消</button><button class="primary-button" :disabled="collaboration.loading">创建事项</button></footer></form></section></div>
  </main>
</template>
