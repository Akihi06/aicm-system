<script setup lang="ts">
import { ref, onMounted, watch, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { confirmAction } from './confirmAction'
import {
  listInvitations, listSpaces, type Space, reminderSettings, type Reminders,
  type Invitation,
  markAllRead,
  listNotifications,
  markNotificationRead,
  getTask,
  type Notification,
} from '../api/collaboration'
import { listMyTasks, type MyTask } from '../api/privateTasks'
import { useAccountStore } from '../stores/account'
import { useCollaborationStore } from '../stores/collaboration'
const collaboration = useCollaborationStore()
const busy = ref(false)
const router = useRouter()
const unreadOnly = ref(false),
  type = ref('')
async function clearUnread() {
  if (
    busy.value ||
    !(await confirmAction('全部标为已读？', '所有类型、所有分页的未读通知都会标为已读。', '全部已读'))
  )
    return
  revision++
  busy.value = true
  try {
    await markAllRead()
    collaboration.unreadCount = 0
    await load(1)
  } catch {
    error.value = '标记失败，请刷新后重试。'
  } finally {
    busy.value = false
  }
}
const page = ref(1),
  total = ref(0),
  items = ref<Notification[]>([])
const settings=ref<Reminders>(), saved=ref(''), saving=ref(false)
async function preferences(save=false){
  saving.value=true
  saved.value=''
  try{
    if(settings.value?.hours===0) settings.value.email=false
    settings.value=await reminderSettings(save?settings.value:undefined)
    if(save){saved.value='提醒设置已保存';await load()}
  }catch(e){saved.value=(e as Error).message}
  finally{saving.value=false}
}
onMounted(()=>preferences())
const categories = [
  ['', '全部消息'],
  ['PENDING', '待处理'],
  ['TASK', '事项变动'],
  ['PRIVATE', '私人提醒'],
  ['SPACE', '空间动态'],
  ['INVITATION', '邀请记录'],
  ['PLATFORM', '审核结果'],
]
const invitations = ref<Invitation[]>([])
const account = useAccountStore()
const handovers = ref<Space[]>([])
const outstanding = ref<MyTask[]>([])
function choose(value: string) {
  type.value = value
  void load(1)
}
const error = ref('')
const labels: Record<string, string> = {
  COMMENT:'任务有新评论', MENTION:'评论中提到了你', REPLY:'回复了你的评论',
  TEAM_DONE:'团队已全部完成', DEADLINE_CHANGED:'截止时间已调整',
  OVERDUE:'事项已逾期', DUE_SOON:'事项即将截止',
  MEMBER_LEFT: '成员退出了空间，请检查分工',
  DEPUTY_GRANTED:'已任命副管理员', DEPUTY_REVOKED:'已取消副管理员',
  TAKEOVER_REQUESTED:'有人申请接管，请在成员与分工中查看', TAKEOVER_CANCELLED:'接管申请已终止',
  TAKEOVER_APPROVED:'接管申请已批准', TAKEOVER_REJECTED:'接管申请已驳回',
  REJOIN_REVIEW:'重新加入的成员有待确认分工',
  TRANSFER_REQUESTED: '发起了管理权转让',
  TRANSFER_REJECTED: '拒绝了管理权转让',
  TRANSFER_CANCELLED: '撤回了管理权转让',
  ADMIN_TRANSFERRED: '空间管理员已变更',
  SPACE_ARCHIVED: '空间已归档',
  SPACE_RESTORED: '空间已恢复',
  SPACE_UPDATED: '空间信息有更新',
  SPACE_INVITATION: '收到空间邀请',
  TASK_ASSIGNED: '收到新分工',
  TASK_UPDATED: '事项内容已更新',
  TASK_EXECUTORS_CHANGED: '执行人员有调整',
}
function payload(item: Notification) {
  try {
    return JSON.parse(item.payloadJson)
  } catch {
    return {}
  }
}
function title(item: Notification) {
  const p = payload(item)
  return (
    p.message ||
    [labels[p.type] || '协作信息有更新', p.spaceName, p.username, p.title, p.changes].filter(Boolean).join(' · ')
  )
}
let revision = 0
async function load(next = page.value, quiet = false) {
  const current = ++revision
  if (!quiet) busy.value = true
  try {
    error.value = ''
    if (type.value === 'PENDING') {
      const [received, mine, spaces] = await Promise.all([listInvitations(quiet), listMyTasks({}, quiet), listSpaces(quiet)])
      if (current !== revision) return
      handovers.value = spaces.filter(s => s.transferTarget && s.transferTarget === account.account?.id)
      invitations.value = received.filter((i) => i.status === 'PENDING')
      outstanding.value = mine.filter((t) => t.status !== 'COMPLETED')
      return
    }
    const data = await listNotifications(next, unreadOnly.value, type.value, quiet)
    if (current !== revision) return
    if (next > 1 && !data.items.length) return await load(1, quiet)
    items.value = data.items
    total.value = data.total
    collaboration.unreadCount = data.unreadCount
    page.value = next
  } catch {
    if (current === revision && !quiet) error.value = '消息加载失败，请重试。'
  } finally {
    if (current === revision && !quiet) busy.value = false
  }
}
async function open(item: Notification) {
  if (busy.value) return
  revision++
  busy.value = true
  try {
    if (item.state === 'UNREAD') {
      await markNotificationRead(item.id)
      collaboration.unreadCount = Math.max(0, collaboration.unreadCount - 1)
    }
    if(item.targetType === 'PRIVATE') await router.push({path:'/tasks',query:{edit:item.targetId}})
    else if (item.targetType === 'PLATFORM')
      await router.push({
        path: '/governance',
        query: {
          record: item.targetId,
          tab: payload(item).type === 'REPORT_RESULT' ? 'reports' : 'actions',
        },
      })
    else if (item.targetType === 'INVITATION')
      await router.push({ path: '/collaboration', query: { invitation: item.targetId } })
    else if (item.targetType === 'TASK') {
      const { task } = await getTask(item.targetId)
      await router.push({ path: '/collaboration', query: { space: task.spaceId, task: task.id, comment:payload(item).commentId } })
    } else
      await router.push({
        path: '/collaboration',
        query: item.targetType === 'SPACE' ? { space: item.targetId, tab:payload(item).type?.startsWith('TAKEOVER')?'members':undefined } : {},
      })
  } catch {
    await load()
    error.value = '暂时无法打开，内容或权限可能已改变。'
  } finally {
    busy.value = false
  }
}
let polling = false
async function synchronize() {
  if (document.hidden || polling || busy.value) return
  polling = true
  try { await load(page.value, true) } finally { polling = false }
}
watch(() => collaboration.unreadCount, synchronize)
const timer = window.setInterval(synchronize, 7500)
onMounted(() => {
  document.addEventListener('visibilitychange', synchronize)
  void load()
})
onUnmounted(() => {
  revision++
  window.clearInterval(timer)
  document.removeEventListener('visibilitychange', synchronize)
})
</script>

<template>
  <main class="desk">
    <div class="page-line">
      <h1>
        消息中心 <small>{{ collaboration.unreadCount }} 条未读</small>
      </h1>
      <button :disabled="busy" class="ghost-button" @click="load(1)">刷新</button>
    </div>
    <details class="reminder-options">
      <summary>截止提醒设置</summary>
      <template v-if="settings">
        <p>本人未完成的事项会收到站内提醒。逾期时也会通知空间主管理员。归档后暂停提醒。</p>
        <label>提前时间
          <select v-model.number="settings.hours">
            <option :value="0">关闭截止和逾期提醒</option>
            <option v-for="h in [1,3,6,12,24,48]" :key="h" :value="h">{{ h }} 小时</option>
          </select>
        </label>
        <label v-if="settings.mailAvailable">
          <input type="checkbox" v-model="settings.email" :disabled="!settings.hours || !settings.verified" /> 同时发送邮件
          <RouterLink v-if="!settings.verified" to="/account">绑定邮箱</RouterLink>
        </label>
        <span v-else>当前提供站内提醒</span>
        <div v-if="settings.mailAvailable && settings.email && settings.hours">
          <label><input type="checkbox" v-model="settings.details" /> 邮件正文显示事项标题和截止时间</label>
          <p v-if="settings.details">示例　「提交课程报告」截止 12 月 20 日 18:00（北京时间） · 剩余 2 小时</p>
          <p v-else>只提醒有事项即将截止或已逾期，不显示标题和时间。</p>
        </div>
        <button class="ghost-button" :disabled="saving" @click="preferences(true)">保存提醒设置</button>
      </template>
      <p role="status" v-if="saved">{{ saved }}</p>
    </details>
    <nav class="task-views" aria-label="消息分类">
      <button
        v-for="[key, label] in categories"
        :key="key"
        :aria-pressed="key === type"
        :disabled="busy"
        @click="choose(key)"
      >
        {{ label }}
      </button>
    </nav>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-else-if="busy" role="status">正在加载…</p>
    <template v-if="type === 'PENDING'">
      <div v-if="!error && !busy">
        <template v-if="handovers.length">
          <h2>待确认的管理权转让 · {{ handovers.length }}</h2>
          <RouterLink class="inbox-row" v-for="s in handovers" :key="s.id"
            :to="{ path: '/collaboration', query: { space: s.id } }">
            <strong>{{ s.name }}</strong><small>查看并回应转让</small>
          </RouterLink>
        </template>
        <h2>空间邀请 · {{ invitations.length }}</h2>
        <p v-if="!invitations.length">没有需要回应的邀请。</p>
        <RouterLink
          class="inbox-row"
          v-for="i in invitations"
          :key="i.id"
          :to="{ path: '/collaboration', query: { invitation: i.id } }"
          ><strong>{{ i.spaceName }}</strong
          >{{ i.message }}<small>处理邀请</small
          ><time>{{ new Date(i.createdAt).toLocaleString('zh-CN') }}</time></RouterLink
        >
        <h2 class="agenda-title">
          未完成事项 · {{ outstanding.length }} <RouterLink to="/tasks?view=pending">查看清单</RouterLink>
        </h2>
        <p v-if="!outstanding.length">没有需要完成的事项。</p>
        <RouterLink
          v-for="item in outstanding"
          :key="item.source + item.id"
          class="inbox-row"
          :to="
            item.source === 'PRIVATE'
              ? { path: '/tasks', query: { edit: item.id } }
              : { path: '/collaboration', query: { space: item.spaceId, task: item.id } }
          "
          ><strong>{{ item.title }}</strong
          ><small>{{ item.spaceName || '私人事项' }}</small
          ><time>{{
            item.dueAt ? new Date(item.dueAt).toLocaleString('zh-CN') + ' 截止' : '无截止时间'
          }}</time></RouterLink
        >
      </div>
    </template>
    <template v-else
      ><div class="work-tools">
        <label
          ><input type="checkbox" :disabled="busy" v-model="unreadOnly" @change="load(1)" />
          仅看未读</label
        >
        <button :disabled="busy || !collaboration.unreadCount" class="ghost-button" @click="clearUnread">
          全部已读
        </button>
      </div>
      <template v-if="!busy && !error"
        ><p v-if="!items.length && (type || unreadOnly)">没有符合筛选条件的通知。</p>
        <p v-else-if="!items.length">暂无通知。新的空间邀请、分工变更和审核结果会显示在这里。</p>
        <button
          :disabled="busy"
          v-for="n in items"
          :key="n.id"
          class="inbox-row"
          :class="{ unread: n.state === 'UNREAD' }"
          @click="open(n)"
        >
          <span>{{ n.state === 'UNREAD' ? '未读' : '已读' }}</span
          >{{ title(n) }}
          <small>{{
            n.targetType === 'INVITATION'
              ? '查看邀请'
              : n.targetType === 'TASK' || n.targetType === 'PRIVATE'
                ? '查看事项'
                : n.targetType === 'PLATFORM'
                  ? '查看结果'
                  : '查看空间'
          }}</small
          ><time>{{ new Date(n.createdAt).toLocaleString() }}</time>
        </button>
        <footer v-if="total > 20">
          <button :disabled="busy || page === 1" @click="load(page - 1)">上一页</button>{{ page
          }}<button :disabled="busy || page * 20 >= total" @click="load(page + 1)">下一页</button>
        </footer></template
      ></template
    >
  </main>
</template>

<style scoped>
.reminder-options {font-size:14px;margin:12px 0;color:var(--muted)}
.reminder-options summary {cursor:pointer;color:var(--accent)}
.reminder-options label,.reminder-options span {display:inline-flex;align-items:center;gap:8px;margin:6px 12px 6px 0}
.reminder-options input {width:auto}
</style>
