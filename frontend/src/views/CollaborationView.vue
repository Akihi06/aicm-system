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
const isAdmin = computed(() => collaboration.current?.members.some(m => m.userId === account.account?.id && m.role === 'SPACE_ADMIN'))

onMounted(async () => { await account.restore(); if (account.account) await collaboration.load() })
async function createSpace() { await collaboration.createSpace(spaceForm); spaceForm.name = ''; spaceForm.description = '' }
async function openTask(id: string) { await collaboration.openTask(id); const t = collaboration.selectedTask!.task; editTaskForm.title=t.title; editTaskForm.requirement=t.requirement||''; editTaskForm.dueAt=t.dueAt?.slice(0,16)||''; replacementExecutors.value=collaboration.selectedTask!.executors.map(e=>e.userId) }
async function createTask() { await collaboration.createTask({ ...taskForm, dueAt: taskForm.dueAt ? new Date(taskForm.dueAt).toISOString() : undefined }); taskForm.title='';taskForm.requirement='';taskForm.dueAt='';taskForm.executorIds=[] }
async function saveTask(){await collaboration.updateTask({title:editTaskForm.title,requirement:editTaskForm.requirement,dueAt:editTaskForm.dueAt?new Date(editTaskForm.dueAt).toISOString():undefined,clearDueAt:!editTaskForm.dueAt})}
async function addComment(){if(!comment.value.trim())return;await collaboration.addComment(comment.value);comment.value=''}
async function removeMember(id:string){if(confirm('移除后该成员立即失去空间访问权限，确定继续？'))await collaboration.removeMember(id)}
async function renameSpace(){const name=window.prompt('新空间名称',collaboration.current?.space.name);if(name)await collaboration.updateSpace({name})}
async function dissolveSpace(){if(window.confirm('解散后普通协作数据将被清除，确定继续？'))await collaboration.dissolve()}
async function deleteTask(){if(window.confirm('确定删除该事项？'))await collaboration.deleteTask()}
</script>

<template>
  <main class="shell collaboration-shell">
    <header class="hero compact"><RouterLink class="back-link" to="/">← 首页</RouterLink><p class="eyebrow">AICM · 共享协作</p><h1>共享空间与事项</h1></header>
    <p v-if="collaboration.error" class="error" role="alert">{{ collaboration.error }}</p>
    <section v-if="!account.account"><h2>需要登录</h2><RouterLink class="button-link" to="/account">前往登录</RouterLink></section>
    <template v-else>
      <section><h2>待处理邀请</h2><p v-if="!collaboration.invitations.length">暂无邀请</p><article v-for="i in collaboration.invitations" :key="i.id" class="status-card"><strong>{{ i.spaceName }}</strong><p>{{ i.message || '邀请你加入共享空间' }}</p><button @click="collaboration.respond(i.id,true)">接受</button><button @click="collaboration.respond(i.id,false)">拒绝</button></article></section>
      <section><h2>协作通知 <span v-if="collaboration.unreadCount">（{{ collaboration.unreadCount }} 条未读）</span></h2><p v-if="!collaboration.notifications.length">暂无通知</p><ul><li v-for="n in collaboration.notifications" :key="n.id"><button class="notification-button" :class="{ unread: n.state === 'UNREAD' }" @click="collaboration.readNotification(n.id)">{{ n.state === 'UNREAD' ? '未读' : '已读' }} · {{ n.targetType }} · {{ new Date(n.createdAt).toLocaleString() }}</button></li></ul></section>
      <section><h2>我的共享空间</h2><form class="inline-form" @submit.prevent="createSpace"><input v-model.trim="spaceForm.name" required maxlength="100" placeholder="空间名称"><input v-model.trim="spaceForm.description" maxlength="1000" placeholder="空间说明"><button :disabled="collaboration.loading">创建空间</button></form><div class="chip-list"><button v-for="s in collaboration.spaces" :key="s.id" @click="collaboration.openSpace(s.id)">{{ s.name }}</button></div></section>
      <template v-if="collaboration.current">
        <section><h2>{{ collaboration.current.space.name }}</h2><p>{{ collaboration.current.space.description || '暂无说明' }}</p><p class="trace">版本 {{ collaboration.current.space.version }}</p><div v-if="isAdmin" class="inline-form"><button @click="renameSpace">修改空间</button><button class="danger" @click="dissolveSpace">解散空间</button></div></section>
        <section><h2>成员</h2><form v-if="isAdmin" class="inline-form" @submit.prevent="collaboration.invite(inviteForm)"><input v-model.trim="inviteForm.inviteeAccount" required placeholder="受邀账号"><input v-model.trim="inviteForm.message" maxlength="200" placeholder="邀请说明"><button>发送邀请</button></form><ul><li v-for="m in collaboration.current.members" :key="m.id">{{ m.username }} · {{ m.role === 'SPACE_ADMIN' ? '管理员' : '成员' }} <button v-if="isAdmin&&m.role==='MEMBER'" @click="removeMember(m.userId)">移除</button></li></ul></section>
        <section v-if="isAdmin"><h2>创建共享事项</h2><form class="stack-form" @submit.prevent="createTask"><label>标题<input v-model.trim="taskForm.title" required maxlength="100"></label><label>要求<textarea v-model.trim="taskForm.requirement" maxlength="2000" /></label><label>截止时间<input v-model="taskForm.dueAt" type="datetime-local"></label><label>执行方式<select v-model="taskForm.executionMode"><option value="SINGLE">一人负责</option><option value="MULTI">多人分别完成</option></select></label><fieldset><legend>执行人员</legend><label v-for="m in collaboration.current.members" :key="m.id"><input v-model="taskForm.executorIds" type="checkbox" :value="m.userId">{{ m.username }}</label></fieldset><button>创建事项</button></form></section>
        <section><h2>共享事项</h2><div class="module-grid"><button v-for="item in collaboration.tasks" :key="item.task.id" class="module-card task-button" @click="openTask(item.task.id)"><strong>{{ item.task.title }}</strong><span>{{ item.task.overallStatus }} · v{{ item.task.version }}</span><span v-if="item.deadlineDisplayState === 'OVERDUE'" class="deadline overdue">已逾期</span><span v-else-if="item.deadlineDisplayState === 'DUE_SOON'" class="deadline due-soon">24 小时内到期</span></button></div></section>
      </template>
      <section v-if="collaboration.selectedTask"><h2>事项详情</h2><p><strong>{{ collaboration.selectedTask.task.title }}</strong></p><p>{{ collaboration.selectedTask.task.requirement || '暂无要求' }}</p><p>整体状态：{{ collaboration.selectedTask.task.overallStatus }}</p><ul><li v-for="e in collaboration.selectedTask.executors" :key="e.userId">{{ e.username }}：{{ e.status }}</li></ul><div v-if="collaboration.selectedTask.executors.some(e=>e.userId===account.account?.id)" class="chip-list"><button v-for="s in ['NOT_STARTED','IN_PROGRESS','COMPLETED'] as ExecutionStatus[]" :key="s" @click="collaboration.updateStatus(s)">设为 {{ s }}</button></div>
        <form v-if="isAdmin" class="stack-form" @submit.prevent="saveTask"><label>标题<input v-model.trim="editTaskForm.title" required maxlength="100"></label><label>要求<textarea v-model.trim="editTaskForm.requirement" maxlength="2000" /></label><label>截止时间<input v-model="editTaskForm.dueAt" type="datetime-local"></label><button>保存公共内容</button><button type="button" class="danger" @click="deleteTask">删除事项</button></form>
        <form v-if="isAdmin" class="stack-form" @submit.prevent="collaboration.replaceExecutors(replacementExecutors,executorReason)"><fieldset><legend>调整执行人员</legend><label v-for="m in collaboration.current?.members" :key="m.id"><input v-model="replacementExecutors" type="checkbox" :value="m.userId">{{ m.username }}</label></fieldset><input v-model.trim="executorReason" required maxlength="300"><button>保存分工</button></form>
        <h3>评论与进度说明</h3><form class="inline-form" @submit.prevent="addComment"><input v-model="comment" required maxlength="2000" placeholder="补充说明"><button>发表</button></form><ul><li v-for="c in collaboration.comments" :key="c.id"><strong>{{ c.authorUsername }}</strong>：{{ c.content }}</li></ul>
        <h3>重要变更记录</h3><ul><li v-for="c in collaboration.changes" :key="c.id">{{ c.changeType }} · {{ c.operatorUsername }} · {{ new Date(c.createdAt).toLocaleString() }}</li></ul>
      </section>
    </template>
  </main>
</template>
