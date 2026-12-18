<script setup lang="ts">
import TaskSteps from '../components/TaskSteps.vue'
import SuccessionPanel from '../components/SuccessionPanel.vue'
import {confirmProgress} from './progress'
import type {ProgressChange} from '../api/privateTasks'
import ProgressSlider from '../components/ProgressSlider.vue'
import { computed, nextTick, onUnmounted, onMounted, reactive, ref } from 'vue'
import { useAccountStore } from '../stores/account'
import { useCollaborationStore } from '../stores/collaboration'
import * as api from '../api/collaboration'
import type {
  ExecutionMode,
  ExecutionStatus,
  Invitation,
  TaskChange,
  TaskDetails,
} from '../api/collaboration'

import { day } from '../domain/taskFilters'
import { confirmAction } from './confirmAction'
import { useRoute, useRouter, onBeforeRouteLeave } from 'vue-router'
const route = useRoute()
const router=useRouter()
const account = useAccountStore()
const collaboration = useCollaborationStore()
const spaceForm = reactive({ name: '', description: '' })
const inviteForm = reactive({ inviteeAccount: '', message: '' })
const taskForm = reactive({
  title: '',
  requirement: '',
  dueAt: '',
  executionMode: 'SINGLE' as ExecutionMode,
  executorIds: [] as string[],
})
const editTaskForm = reactive({ title: '', requirement: '', dueAt: '' })
const executorReason = ref('重新分配执行人员')
const replacementExecutors = ref<string[]>([])
const stepsPanel=ref<InstanceType<typeof TaskSteps>>()
const createWeights=ref<Record<string,number>>({})
const editWeights=ref<Record<string,number>>({})
const availablePeople=computed(()=>collaboration.selectedTask?.executors.filter(e=>!e.suspended &&
  collaboration.current?.members.some(m=>m.userId===e.userId)) ?? [])
function weights(ids:string[],values:Record<string,number>){
  return Object.fromEntries(ids.map(id=>[id,ids.length===1?1:values[id]??1]))
}
function weighted(item:TaskDetails){
  return item.executors.some(e=>(e.workload??1)!==(item.executors[0]?.workload??1))
}
function share(item:TaskDetails,weight:number){
  return (weight*100/item.executors.reduce((sum,e)=>sum+(e.workload??1),0)).toFixed(1)+'%'
}
const tab = ref('事项列表')
const query = ref(''),
  assignee = ref(''),
  status = ref('')
const sent = ref<Invitation[]>([]),
  activity = ref<TaskChange[]>([])
const modes: Record<string, string> = { SINGLE: '一人负责', MULTI: '多人分别完成' }
const inviteStatus: Record<string, string> = {
  PENDING: '等待回应',
  ACCEPTED: '已接受',
  CANCELLED: '已撤回',
  REJECTED: '已拒绝',
}
const spaceLabels: Record<string, string> = {
  CREATED: '创建了空间',
  MEMBER_JOINED: '加入了空间',
  MEMBER_LEFT: '退出了空间',
  MEMBER_REMOVED: '移除了成员',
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
  SPACE_UPDATED: '修改了空间设置',
  INVITATION_CANCELLED: '撤回了邀请',
}
const drafts = reactive<Record<string, string>>({})
const comment = computed({
  get: () => drafts[collaboration.selectedTask?.task.id || ''] || '',
  set: (value) => {
    if (collaboration.selectedTask) drafts[collaboration.selectedTask.task.id] = value
  },
})
const editMode = ref<ExecutionMode>('SINGLE')
const originalContent = ref(''),
  originalAssignment = ref('')
function assignmentKey() {
  return JSON.stringify([editMode.value, replacementExecutors.value, executorReason.value,weights(replacementExecutors.value,editWeights.value)])
}
function dirty() {
  return (
    !!collaboration.selectedTask &&
    (originalContent.value !== JSON.stringify(editTaskForm) ||
      originalAssignment.value !== assignmentKey())
  )
}
const spaceSearch = ref('')
const spaceGroups = computed(() => {
  const filtered = collaboration.spaces.filter((s) =>
    s.name.toLowerCase().includes(spaceSearch.value.trim().toLowerCase()),
  )
  return [
    { label: '我管理的', items: filtered.filter(s => !s.archivedAt && (s.adminId === account.account?.id || s.deputy)) },
    { label: '我加入的', items: filtered.filter(s => !s.archivedAt && s.adminId !== account.account?.id && !s.deputy) },
    { label: '已归档', items: filtered.filter(s => s.archivedAt) },
  ]
    .filter((group) => group.items.length)
})
const dueDate = ref('')
const dueEnd = ref('')
const inverted = computed(() => !!dueEnd.value && dueDate.value > dueEnd.value)
const originalDue = ref('')
const summary = computed(() => [
  { key: '', label: '全部', total: collaboration.tasks.length },
  { key: 'UNFINISHED', label: '未完成', total: collaboration.tasks.filter(t => t.task.overallStatus !== 'COMPLETED').length },
  {
    key: 'NOT_STARTED',
    label: '未开始',
    total: collaboration.tasks.filter((t) => t.task.overallStatus === 'NOT_STARTED').length,
  },
  ...(collaboration.tasks.some(missing)
    ? [{ key: 'UNASSIGNED', label: '待改派', total: collaboration.tasks.filter(missing).length }]
    : []),
  {
    key: 'IN_PROGRESS',
    label: '进行中',
    total: collaboration.tasks.filter((t) => t.task.overallStatus === 'IN_PROGRESS').length,
  },
  {
    key: 'COMPLETED',
    label: '已完成',
    total: collaboration.tasks.filter((t) => t.task.overallStatus === 'COMPLETED').length,
  },
  { key: 'OVERDUE', label: '已逾期', total: collaboration.tasks.filter(isOverdue).length },
])
function isOverdue(t: TaskDetails) {
  return !archived.value && t.task.overallStatus !== 'COMPLETED' && t.deadlineDisplayState === 'OVERDUE'
}
function missing(t: TaskDetails) {
  return t.executors.some(
    (e) => e.status !== 'COMPLETED' && (e.suspended || !collaboration.current?.members.some((m) => m.userId === e.userId)),
  )
}
const rows = computed(() =>
  collaboration.tasks.filter(
    (t) =>
      (!query.value ||
        [t.task.title, t.task.requirement, ...t.executors.map((e) => e.username)]
          .join(' ')
          .toLowerCase()
          .includes(query.value.toLowerCase())) &&
      (!dueDate.value || (t.task.dueAt && day(Date.parse(t.task.dueAt)) >= dueDate.value)) &&
      (!dueEnd.value || (t.task.dueAt && day(Date.parse(t.task.dueAt)) <= dueEnd.value)) &&
      (!assignee.value || t.executors.some((e) => e.userId === assignee.value)) &&
      (!status.value ||
        (status.value === 'UNFINISHED' ? t.task.overallStatus !== 'COMPLETED' : status.value === 'OVERDUE'
          ? isOverdue(t)
          : status.value === 'UNASSIGNED'
            ? missing(t)
            : t.task.overallStatus === status.value)),
  ),
)
function workload(id: string) {
  return collaboration.tasks.filter((t) =>
    t.executors.some((e) => e.userId === id && e.status !== 'COMPLETED'),
  ).length
}
function filterBy(id = '', key = '') {
  tab.value = '事项列表'
  query.value = ''
  dueDate.value = ''
  dueEnd.value = ''
  assignee.value = id
  status.value = key
}
async function switchTab(name: string) {
  if (name === '成员与分工') {
    const id = activeSpaceId.value!
    const [current, tasks, invitations] = await Promise.all([
      api.getSpace(id),
      api.listTasks(id),
      isAdmin.value ? api.sentInvitations(id) : Promise.resolve([]),
    ])
    collaboration.current = current
    collaboration.tasks = tasks
    sent.value = invitations
  }
  if (name === '协作动态') activity.value = await api.listSpaceChanges(activeSpaceId.value!)
  tab.value = name
}
async function leave() {
  const n = workload(account.account!.id)
  if (
    !(await confirmAction(
      '退出「' + collaboration.current?.space.name + '」？',
      (n ? '你还有 ' + n + ' 项未完成，退出后将保留进度并标为待改派。' : '') +
        '退出后将无法查看空间内容，本空间未发表的评论也会清除。重新加入需要邀请。',
      '退出空间',
    ))
  )
    return
  await perform(async () => {
    const id = activeSpaceId.value!
    await api.leaveSpace(id)
    for (const t of collaboration.tasks) delete drafts[t.task.id]
    collaboration.spaces = collaboration.spaces.filter((s) => s.id !== id)
    collaboration.current = null
    collaboration.tasks = []
    clearContext()
    switching.value=true
    await router.replace('/collaboration')
  }, '已退出空间。')
}
function canResend(inv: Invitation) {
  return (
    !collaboration.current?.members.some((m) => m.userId === inv.inviteeId) &&
    sent.value.find((i) => i.inviteeId === inv.inviteeId)?.id === inv.id
  )
}
async function revoke(inv: Invitation) {
  if (
    await confirmAction(
      '撤回给 ' + inv.inviteeUsername + ' 的邀请？',
      '对方将无法通过这条邀请加入空间。',
      '撤回邀请',
    )
  )
    await perform(async () => {
      await api.cancelInvitation(inv.spaceId, inv.id)
      inv.status = 'CANCELLED'
    }, '邀请已撤回。')
}
function reInvite(inv: Invitation) {
  inviteForm.inviteeAccount = inv.inviteeUsername
  inviteForm.message = inv.message || ''
  showInviteForm.value = true
}
async function closeTask() {
  if (busy.value || !collaboration.selectedTask) return
  if (
    (dirty() || stepsPanel.value?.dirty()) &&
    !(await confirmAction('放弃未保存的修改？', '尚未保存的事项内容或分工会丢失。', '放弃修改'))
  )
    return
  collaboration.selectedTask = null
  replyTo.value=undefined
  if(route.query.task) await router.replace({path:'/collaboration',query:{space:activeSpaceId.value}})
  notice.value = collaboration.error = ''
  showTaskEditor.value = false
}
async function saveAssignment() {
  await collaboration.replaceExecutors(replacementExecutors.value, executorReason.value, editMode.value, weights(replacementExecutors.value,editWeights.value))
  originalAssignment.value = assignmentKey()
  showTaskEditor.value = dirty()
}
function unsaved() {
  return (
    dirty() ||
    Object.values(drafts).some((s) => s.trim()) ||
    modalChanged()
  )
}
onBeforeRouteLeave(
  () => !account.account || !unsaved() || confirmAction('离开共享空间？', '未保存的编辑或未发表的评论会丢失。', '离开页面'),
)
function beforeUnload(e: BeforeUnloadEvent) {
  if (unsaved()) {
    e.preventDefault()
    e.returnValue = true
  }
}
onMounted(() => window.addEventListener('beforeunload', beforeUnload))
onUnmounted(() => window.removeEventListener('beforeunload', beforeUnload))
const showSpaceForm = ref(false)
const showInviteForm = ref(false)
const showTaskForm = ref(false)
const showTaskEditor = ref(false)
const editingSpace = ref(false)
const busy = ref(false)
const notice = ref('')
const detail = ref<HTMLDialogElement>()
const changeLabels: Record<string, string> = {
  CREATED: '创建事项',
  CONTENT_UPDATED: '修改事项',
  EXECUTORS_REPLACED: '调整分工',
  EXECUTION_STATUS: '更新进度',
}
const invalidAssignment = (mode: ExecutionMode, ids: string[]) =>
  mode === 'SINGLE' ? ids.length !== 1 : ids.length < 2
const guidance = (mode: ExecutionMode) =>
  mode === 'SINGLE' ? '请选择 1 位执行人' : '请至少选择 2 位执行人'
async function perform(action: () => Promise<void>, success = '') {
  if (busy.value) return
  generation++
  busy.value = true
  collaboration.error = notice.value = ''
  try {
    await action()
    if (success) notice.value = success
  } catch (e) {
    collaboration.error = e instanceof Error ? e.message : '请求失败，请重试'
  } finally {
    busy.value = false
  }
}
function clearContext() {
  filterBy()
  sent.value = []
  activity.value = []
  showTaskEditor.value = false
  createWeights.value={}
  taskForm.executorIds = []
  replacementExecutors.value = []
  executorReason.value = '重新分配执行人员'
  Object.assign(taskForm, { title: '', requirement: '', dueAt: '', executionMode: 'SINGLE' })
  Object.assign(inviteForm, { inviteeAccount: '', message: '' })
}
const switching=ref(false)
const lastSpaceKey='aicm-space-'+account.account?.id
const replyTo=ref<api.TaskComment>()
const mentionId=ref('')
const commentField=ref<HTMLInputElement>()
const syncNote=ref('')
let syncing=false, disposed=false, generation=0
function remember(id:string){
  switching.value=false
  try { sessionStorage.setItem(lastSpaceKey,id) } catch {}
}
function mention(){
  if(mentionId.value) comment.value += (comment.value.endsWith(' ') || !comment.value ? '' : ' ')+'@'+memberName(mentionId.value)+' '
  mentionId.value=''
  commentField.value?.focus()
}
async function setDeputy(m:api.SpaceMember){
  const label=m.deputy?'取消副管理员':'设为副管理员'
  if(!await confirmAction(label+' · '+m.username+'？','副管理员可以邀请、移除普通成员和维护任务，不能转让、归档或解散空间。',label))return
  await perform(async()=>{
    await api.setDeputy(activeSpaceId.value!,m.userId,!m.deputy)
    await collaboration.refreshAfterSave(()=>switchTab('成员与分工'))
  },'成员权限已更新。')
}
function blocked(){
  return disposed || busy.value || document.hidden || showSpaceForm.value || showTaskForm.value || showInviteForm.value
}
async function synchronize(){
  const id=activeSpaceId.value, selected=collaboration.selectedTask, seq=generation
  if(!id || syncing || blocked())return
  syncing=true
  try {
    const next=await api.syncSpace(id,selected?.task.id)
    if(blocked() || seq!==generation || id!==activeSpaceId.value || selected!==collaboration.selectedTask)return
    syncNote.value=''
    const previous=collaboration.current!.space
    const updated=next.current.space
    updated.deputy=next.current.members.some(m=>m.userId===account.account?.id && m.deputy)
    if(previous.archivedAt!==updated.archivedAt || previous.adminId!==updated.adminId)
      notice.value=updated.archivedAt?'空间已归档，仅可查看历史内容。':'空间信息已更新。'
    collaboration.current=next.current
    collaboration.spaces=collaboration.spaces.map(s=>s.id===id?updated:s)
    collaboration.tasks=next.tasks
    if(selected) {
      const fresh=next.tasks.find(t=>t.task.id===selected.task.id)
      if(!fresh){
        collaboration.selectedTask=null
        notice.value='该事项已删除或不可用。'
        return
      }
      collaboration.comments=next.comments
      collaboration.changes=next.changes
      if(dirty() && fresh.task.version!==selected.task.version){
        syncNote.value='事项有更新，已保留当前编辑。保存时会检查冲突。'
      } else if(!dirty() && fresh.task.version!==selected.task.version){
        const editing=showTaskEditor.value
        collaboration.selectedTask=fresh
        await initDetail()
        showTaskEditor.value=editing || showTaskEditor.value
      } else if(!dirty()) collaboration.selectedTask=fresh
    }
  } catch(e){
    if(disposed || id!==activeSpaceId.value || seq!==generation)return
    if(e instanceof Error && /权限|空间已不可用|空间不存在/.test(e.message)){
      collaboration.current=collaboration.selectedTask=null
      collaboration.spaces=collaboration.spaces.filter(s=>s.id!==id)
      collaboration.tasks=[]
      switching.value=true
      notice.value='空间已不可用或你已不再是成员。'
    }else syncNote.value='同步暂时中断，稍后自动重试。'
  }finally{syncing=false}
}
let timer:number
onMounted(()=>{
  timer=window.setInterval(synchronize,4000)
  document.addEventListener('visibilitychange',synchronize)
  window.addEventListener('focus',synchronize)
})
onUnmounted(()=>{
  disposed=true
  clearInterval(timer)
  document.removeEventListener('visibilitychange',synchronize)
  window.removeEventListener('focus',synchronize)
})
async function switchSpace(id: string, initial = false) {
  await collaboration.openSpace(id)
  remember(id)
  if (!initial) await router.replace({path:"/collaboration",query:{space:id}})
  syncNote.value=''
  clearContext()
}
async function respond(id: string, spaceId: string, accept: boolean) {
  await perform(
    async () => {
      await collaboration.respond(id, accept)
      if (accept) await collaboration.refreshAfterSave(() => switchSpace(spaceId))
    },
    accept ? '已加入空间，可查看分工。' : '已拒绝邀请。',
  )
}
function spaceDialog(edit: boolean) {
  impact.value = null
  typedName.value = nominee.value = ''
  editingSpace.value = edit
  collaboration.error = ''
  const current = edit ? collaboration.current?.space : null
  Object.assign(spaceForm, { name: current?.name || '', description: current?.description || '' })
  showSpaceForm.value = true
}
function modalChanged(){
  const original = editingSpace.value ? collaboration.current?.space : undefined
  return (showSpaceForm.value && (spaceForm.name !== (original?.name || '') || spaceForm.description !== (original?.description || ''))) ||
    (showTaskForm.value && !!(taskForm.title || taskForm.requirement || taskForm.dueAt || taskForm.executorIds.length)) ||
    (showInviteForm.value && !!(inviteForm.inviteeAccount || inviteForm.message))
}
async function closeModal() {
  if (collaboration.selectedTask) return
  if (busy.value) return
  if (modalChanged() && !await confirmAction('放弃本次编辑？','未提交的表单内容会丢失。','放弃编辑')) return
  if(showTaskForm.value)createWeights.value={}
  if (showTaskForm.value) Object.assign(taskForm,{title:'',requirement:'',dueAt:'',executorIds:[],executionMode:'SINGLE'})
  if (showInviteForm.value) Object.assign(inviteForm,{inviteeAccount:'',message:''})
  showSpaceForm.value = showInviteForm.value = showTaskForm.value = false
  collaboration.error = ''
}

const archived = computed(() => !!collaboration.current?.space.archivedAt)
const deputy = computed(() => collaboration.current?.members.some(m=>m.userId===account.account?.id && m.deputy))
const isAdmin = computed(() => !archived.value && (isManager.value || deputy.value))
const isManager = computed(() =>
  collaboration.current?.members.some(
    (member) => member.userId === account.account?.id && member.role === 'SPACE_ADMIN',
  ),
)
const activeSpaceId = computed(() => collaboration.current?.space.id)
const statusLabels: Record<ExecutionStatus, string> = {
  NOT_STARTED: '未开始',
  IN_PROGRESS: '进行中',
  COMPLETED: '已完成',
}

onMounted(() =>
  perform(async () => {
    if (!account.account) return
    let previous = activeSpaceId.value
    try { previous = sessionStorage.getItem(lastSpaceKey) || previous } catch {}
    collaboration.current = collaboration.selectedTask = null
    collaboration.tasks = []
    await collaboration.load()
    const invitation = route.query.invitation
    if (invitation) {
      switching.value=true
      const index = collaboration.invitations.findIndex((i) => i.id === invitation)
      if (index < 0) notice.value = '这条邀请已处理或已失效。'
      else collaboration.invitations.unshift(...collaboration.invitations.splice(index, 1))
      return
    }
    const space = collaboration.spaces.find((s) => s.id === (route.query.space || previous))
    if (route.query.space && !space) throw new Error('该空间已不可用或你已不是成员，请选择其他空间。')
    const id = space?.id || collaboration.spaces[0]?.id
    if (id) await switchSpace(id,true)
    else switching.value=true
    if(id && route.query.tab==='members') await switchTab('成员与分工')
    const taskId = route.query.task
    if (typeof taskId === 'string') {
      if (!collaboration.tasks.some((t) => t.task.id === taskId))
        throw new Error('这条事项已不可用，请查看其他分工。')
      await openTask(taskId)
      if(typeof route.query.comment==='string'){
        await nextTick()
        document.getElementById('comment-'+route.query.comment)?.scrollIntoView({block:'center'})
      }
    }
  }),
)
async function createSpace() {
  if (editingSpace.value)
    await collaboration.updateSpace({ ...spaceForm, clearDescription: !spaceForm.description })
  else {
    await collaboration.createSpace(spaceForm)
    if(activeSpaceId.value) {
      remember(activeSpaceId.value)
      await router.replace({path:'/collaboration',query:{space:activeSpaceId.value}})
    }
  }
  clearContext()
  spaceForm.name = ''
  spaceForm.description = ''
  showSpaceForm.value = false
}

async function inviteMember() {
  await collaboration.invite(inviteForm)
  inviteForm.inviteeAccount = ''
  inviteForm.message = ''
  showInviteForm.value = false
  await collaboration.refreshAfterSave(() => switchTab('成员与分工'))
}

async function openTask(id: string) {
  replyTo.value=undefined
  await collaboration.openTask(id)
  await initDetail()
  if (route.query.task !== id) await router.replace({path:'/collaboration',query:{space:activeSpaceId.value,task:id}})
}
async function initDetail() {
  const task = collaboration.selectedTask!.task
  editTaskForm.title = task.title
  editTaskForm.requirement = task.requirement || ''
  originalDue.value = editTaskForm.dueAt = task.dueAt
    ? new Date(Date.parse(task.dueAt) - new Date(task.dueAt).getTimezoneOffset() * 60000)
        .toISOString()
        .slice(0, 16)
    : ''
  replacementExecutors.value = collaboration
    .selectedTask!.executors.filter(e=>!e.suspended).map((executor) => executor.userId)
    .filter((id) => collaboration.current?.members.some((member) => member.userId === id))
  showTaskEditor.value = false
  await nextTick()
  editWeights.value=Object.fromEntries(collaboration.selectedTask!.executors.map(e=>[e.userId,e.workload??1]))
  editMode.value = task.executionMode
  executorReason.value = '重新分配执行人员'
  originalContent.value = JSON.stringify(editTaskForm)
  originalAssignment.value = assignmentKey()
  if (!detail.value?.open) detail.value?.showModal()
  if (isAdmin.value && collaboration.selectedTask && missing(collaboration.selectedTask))
    showTaskEditor.value = true
}

async function createTask() {
  await collaboration.createTask({
    ...taskForm,
    workloads:weights(taskForm.executorIds,createWeights.value),
    dueAt: taskForm.dueAt ? new Date(taskForm.dueAt).toISOString() : undefined,
  })
  filterBy()
  if (collaboration.selectedTask) await initDetail()
  taskForm.title = ''
  taskForm.requirement = ''
  taskForm.dueAt = ''
  createWeights.value={}
  taskForm.executorIds = []
  showTaskForm.value = false
}

async function saveTask() {
  await collaboration.updateTask({
    title: editTaskForm.title,
    requirement: editTaskForm.requirement,
    clearRequirement: !editTaskForm.requirement,
    ...(editTaskForm.dueAt === originalDue.value ? {} : editTaskForm.dueAt
      ? { dueAt: new Date(editTaskForm.dueAt).toISOString() }
      : { clearDueAt: true }),
  })
  originalContent.value = JSON.stringify(editTaskForm)
  showTaskEditor.value = dirty()
}

async function addComment() {
  if (!comment.value.trim()) return
  await collaboration.addComment(comment.value,replyTo.value?.id)
  replyTo.value=undefined
  comment.value = ''
}

async function removeMember(id: string) {
  const pending = collaboration.tasks.filter((item) =>
    item.executors.some((executor) => executor.userId === id && executor.status !== 'COMPLETED'),
  )
  const warning = pending.length
    ? `该成员还有 ${pending.length} 项未完成的分工。移除后请重新分配。\n`
    : ''
  const member = collaboration.current?.members.find((m) => m.userId === id)
  if (
    !(await confirmAction(
      '移除成员 ' + member?.username + '？',
      warning + '对方会立即失去空间访问权限。',
      '移除成员',
    ))
  )
    return
  await perform(
    async () => {
      await collaboration.removeMember(id)
      replacementExecutors.value = replacementExecutors.value.filter((userId) => userId !== id)
    },
    '成员已移除。' + (pending.length ? '请重新分配未完成的事项。' : ''),
  )
}

const nominee = ref('')
const impact = ref<api.Impact | null>(null)
const typedName = ref('')
const pending = computed(() => collaboration.current?.space.transferTarget)
const mine = computed(() => collaboration.selectedTask?.executors.find(e => e.userId === account.account?.id))
function memberName(id?: string) {
  return collaboration.current?.members.find(m => m.userId === id)?.username || '已离开成员'
}
async function transfer(action: api.TransferAction) {
  const space = collaboration.current!.space
  const notes = { REQUEST: '已发出转让邀请，对方接受前你仍是管理员。', ACCEPT: '你已接任空间管理员。',
    REJECT: '已拒绝转让。', CANCEL: '已撤回转让。' }
  await perform(async () => {
    await api.transfer(space, action, action === 'REQUEST' ? nominee.value : undefined)
    showSpaceForm.value = false
    await collaboration.refreshAfterSave(() => switchSpace(space.id))
  }, notes[action])
}
async function archiveSpace(archive: boolean) {
  const space = collaboration.current!.space
  const overdue = collaboration.tasks.filter(t=>t.task.overallStatus!=='COMPLETED' && t.task.dueAt && Date.parse(t.task.dueAt)<Date.now()).length
  if (archive && !(await confirmAction('归档「' + space.name + '」？',
    '所有成员只能查看历史内容，事项将从我的任务移除，待处理的加入邀请会撤回。管理员可以恢复空间。', '确认归档'))) return
  await perform(async () => {
    await api.archive(space, archive)
    showSpaceForm.value = false
    await collaboration.refreshAfterSave(() => switchSpace(space.id))
  }, archive ? '空间已归档。' : overdue ? '空间已恢复，有 '+overdue+' 条事项已逾期，请核对截止时间。' : '空间已恢复，可以继续协作。')
}
async function previewDissolution() {
  await perform(async () => {
    typedName.value = ''
    impact.value = await api.getImpact(collaboration.current!.space)
  })
}
async function dissolveSpace() {
  const review = impact.value
  if (!review || typedName.value !== review.name) return
  await perform(async () => {
    const orphaned = collaboration.tasks.map((t) => t.task.id)
    await collaboration.dissolve({ ...review, name: typedName.value })
    for (const key of orphaned) delete drafts[key]
    collaboration.selectedTask = null
    showSpaceForm.value = false
    clearContext()
    switching.value=true
    await router.replace('/collaboration')
  }, '空间已解散。')
}
async function deleteTask() {
  if (
    await confirmAction(
      '删除共享事项？',
      '“' + collaboration.selectedTask?.task.title + '”将从所有执行人的分工中移除。',
      '确认删除',
    )
  )
    await perform(async () => {
      const id = collaboration.selectedTask!.task.id
      await collaboration.deleteTask()
      delete drafts[id]
      await router.replace({path:'/collaboration',query:{space:activeSpaceId.value}})
    }, '已删除共享事项。')
}
async function updateStatus(input:ProgressChange) {
  const task=collaboration.selectedTask?.task, member=mine.value
  if(!task||!member||busy.value)return
  let status
  try {status=await confirmProgress(input,task.id,true,member.userId)}
  catch {notice.value='暂时无法核对子任务，请重试。';return}
  if(status===null)return
  if(task.id!==collaboration.selectedTask?.task.id || task.version!==collaboration.selectedTask.task.version || member.version!==mine.value?.version){
    notice.value='分工或进度已变化，请核对最新状态。'
    return
  }
  await perform(async () => {
    await collaboration.updateStatus(status, member.version)
  }, status === 'RESTORE' ? '已恢复完成前的进度。' : typeof status==='number'?'你的进度已更新为 ' + status + '%':'我的进度已更新。')
}
function changeSnapshot(value?: string) {
  if (!value) return '无'
  try {
    const parsed = JSON.parse(value) as Record<string, unknown>
    const labels: Record<string, string> = {
      title: '标题',
      requirement: '要求',
      dueAt: '截止',
      description: '描述',
      name: '名称',
      executors: '执行人', workloads: '工作量',
      executionMode: '执行方式',
      status: '状态',
      automatic: '子任务自动计算', executor: '执行人',
      previousProgress: '原执行人进度',
      progressPercent: '进度（%）',
      reason: '原因',
    }
    const member = (id: string) => collaboration.current?.members.find(m => m.userId === id)?.username || '已离开成员 ' + id.slice(0, 4)
    if (parsed.workloads && typeof parsed.workloads === 'object') {
      parsed.workloads = Object.entries(parsed.workloads).map(([id, weight]) =>
        member(id) + ' ' + weight + ' 份').join('、') || '默认等权'
    }
    return Object.entries(parsed)
      .map(
        ([key, item]) =>
          `${labels[key] || key}：${item == null ? '无' : key === 'executionMode' ? modes[String(item)] : key === 'dueAt' ? new Date(String(item)).toLocaleString() : key === 'status' ? statusLabels[item as ExecutionStatus] : Array.isArray(item) ? item.map(member).join('、') : String(item)}`,
      )
      .join('；')
  } catch {
    return value
  }
}
</script>

<template>
  <main class="workspace-shell" @keydown.esc="closeModal">
    <p v-if="notice && !collaboration.selectedTask" class="saved-note" role="status">{{ notice }}</p>
    <p v-if="busy && collaboration.current" class="saving-line" role="status">处理中…</p>

    <p
      v-if="
        collaboration.error &&
        !collaboration.selectedTask &&
        !showSpaceForm &&
        !showInviteForm &&
        !showTaskForm
      "
      class="workspace-alert"
      role="alert"
    >
      {{ collaboration.error }}
    </p>

    <section v-if="!account.account" class="workspace-login-state">
      <div>
        <span class="empty-icon">↗</span>
        <h1>登录后开始协作</h1>
        <p>查看共享空间、接受邀请并更新事项进度。</p>
        <RouterLink class="primary-link" to="/account">前往登录</RouterLink>
      </div>
    </section>

    <div
      v-else
      class="workspace-layout team-layout"
      :inert="busy || showSpaceForm || showInviteForm || showTaskForm"
    >
      <button class="mobile-switch ghost-button" :aria-expanded="switching" @click="switching=!switching">
        <strong>{{ switching ? '收起空间列表' : (collaboration.current?.space.name || '选择空间') }}</strong>
        <span v-if="collaboration.invitations.length">{{ collaboration.invitations.length }} 条邀请</span>
        {{ switching ? '⌃' : '切换空间 ⌄' }}
      </button>
      <aside class="space-sidebar" :class="{ expanded:switching || !collaboration.current }">
        <div class="sidebar-heading">
          <div>
            <h1>我的空间</h1>
          </div>
          <button class="ghost-button" type="button" @click="spaceDialog(false)">新建</button>
        </div>

        <div v-if="collaboration.invitations.length" class="invitation-panel">
          <strong>待处理邀请</strong>
          <article
            v-for="invitation in collaboration.invitations"
            :key="invitation.id"
            :class="{ highlight: route.query.invitation === invitation.id }"
          >
            <span>{{ invitation.spaceName }}</span>
            <p>{{ invitation.message || '邀请你加入共享空间' }}</p>
            <div>
              <button type="button" @click="respond(invitation.id, invitation.spaceId, true)">接受</button
              ><button
                class="ghost-button"
                type="button"
                @click="respond(invitation.id, invitation.spaceId, false)"
              >
                拒绝
              </button>
            </div>
          </article>
        </div>

        <input
          v-if="collaboration.spaces.length"
          class="space-search"
          type="search"
          aria-label="搜索空间"
          placeholder="搜索空间"
          v-model="spaceSearch"
        />
        <div class="space-list" aria-label="共享空间列表">
          <p v-if="spaceSearch && !spaceGroups.length">没有匹配的空间</p>
          <template v-for="group in spaceGroups" :key="group.label"
            ><h2>{{ group.label }} · {{ group.items.length }}</h2>
            <button
              v-for="space in group.items"
              :key="space.id"
              type="button"
              :class="{ active: activeSpaceId === space.id }"
              :aria-pressed="activeSpaceId === space.id"
              @click="perform(() => switchSpace(space.id))"
            >
              {{ space.name }}
            </button></template
          >

        </div>

        <div class="sidebar-footer">
          <RouterLink :to="{ path: '/governance', query: { space: activeSpaceId } }"
            >举报空间或内容</RouterLink
          >
        </div>
      </aside>

      <section class="workspace-main">
        <small v-if="syncNote && !collaboration.selectedTask" role="status">{{ syncNote }}</small>
        <div v-if="!collaboration.current && busy" role="status">正在加载空间…</div>
        <div v-else-if="!collaboration.current" class="space-welcome">
          <template v-if="collaboration.invitations.length">
            <h2>你有 {{ collaboration.invitations.length }} 条空间邀请</h2>
            <p>在「我的空间」中选择接受或拒绝。接受后就能查看分工、更新进度。</p>
          </template>
          <template v-else-if="collaboration.spaces.length">
            <h2>选择一个共享空间</h2>
            <p>从「我的空间」中选择空间，查看事项和成员。</p>
          </template>
          <template v-else>
            <h2>和小组一起安排任务</h2>
            <p>为课程或项目创建空间，邀请组员后，就可以分配事项、查看进度和讨论细节。</p>
            <button class="primary-button" type="button" @click="spaceDialog(false)">创建空间</button>
            <h3>小组已经有空间了？</h3>
            <p>请把你的账号 <strong>{{ account.account.username }}</strong> 发给空间管理员。收到邀请后，在「我的空间」中点“接受”即可加入。</p>
            <RouterLink to="/notifications">查看消息中心</RouterLink>
          </template>
        </div>

        <template v-else>
          <header class="space-header">
            <div>
              <div class="space-title-line">
                <h2>{{ collaboration.current.space.name }}</h2>
                <span v-if="isManager" class="role-badge">空间管理员</span
                ><span v-else class="role-badge member">{{ deputy?'副管理员':'成员' }}</span>
              </div>
              <p v-if="collaboration.current.space.description">{{ collaboration.current.space.description }}</p>
              <p>创建者 {{ collaboration.current.space.creatorName }} · 管理员 {{ memberName(collaboration.current.space.adminId) }}</p>
            </div>
            <div v-if="isAdmin" class="space-actions">
              <button class="ghost-button" @click="showInviteForm = true">邀请成员</button
              ><button v-if="isManager" class="ghost-button" type="button" @click="spaceDialog(true)">空间设置</button>
            </div>
            <button v-if="!isManager" class="ghost-button" @click="leave">退出空间</button>
          </header>
          <section v-if="archived" class="space-state">
            <span>已归档 · 仅可查看历史内容</span>
            <button v-if="isManager" class="ghost-button" @click="archiveSpace(false)">恢复空间</button>
          </section>
          <section v-else-if="pending" class="space-state">
            <template v-if="pending === account.account?.id">
              <span>管理员邀请你接任。接受后，你将负责成员、事项和空间管理，原管理员将成为普通成员。</span>
              <button class="primary-button" @click="transfer('ACCEPT')">接受管理权</button>
              <button class="ghost-button" @click="transfer('REJECT')">拒绝转让</button>
            </template>
            <template v-else>
              <span>等待 {{ memberName(pending) }} 确认接任管理员。</span>
              <button v-if="isManager" class="ghost-button" @click="transfer('CANCEL')">撤回转让</button>
            </template>
          </section>
          <nav class="work-tabs" aria-label="空间内容">
            <button
              v-for="name in ['事项列表', '成员与分工', '协作动态']"
              :key="name"
              :aria-pressed="name === tab"
              @click="perform(() => switchTab(name))"
            >
              {{ name }}
            </button>
          </nav>
          <template v-if="tab === '事项列表'">
            <div class="work-summary">
              <button
                v-for="s in summary"
                :key="s.key"
                :aria-pressed="status === s.key"
                @click="status = s.key"
              >
                {{ s.label }} <strong>{{ s.total }}</strong>
              </button>
            </div>
            <div class="work-tools">
              <input
                type="search"
                v-model.trim="query"
                placeholder="搜索事项或执行人"
                aria-label="搜索事项或执行人"
              />
              <select v-model="assignee" aria-label="按执行人筛选">
                <option value="">全部执行人</option>
                <option v-for="m in collaboration.current.members" :key="m.id" :value="m.userId">
                  {{ m.username }}
                </option>
              </select>
              <label>截止起始日<input type="date" v-model="dueDate" /></label>
              <label>截止结束日<input type="date" v-model="dueEnd" /></label>
              <span v-if="inverted" role="alert">结束日期不能早于开始日期。</span
              ><button
                v-if="query || status || assignee || dueDate || dueEnd"
                class="ghost-button"
                @click="filterBy()"
              >
                重置
              </button>
              <button v-if="isAdmin" class="primary-button" @click="showTaskForm = true">
                ＋ 新建事项
              </button>
            </div>
            <button
              v-if="isAdmin && collaboration.tasks.some(missing)"
              class="work-warning"
              @click="filterBy('', 'UNASSIGNED')"
            >
              有成员已离开，查看 {{ collaboration.tasks.filter(missing).length }} 项待改派事项 →
            </button>
            <div v-if="!rows.length" class="task-empty">
              <h3>{{ collaboration.tasks.length ? '没有符合条件的事项' : '还没有共享事项' }}</h3>
              <button v-if="collaboration.tasks.length" class="ghost-button" @click="filterBy()">
                清除筛选
              </button>
              <p v-else>
                {{ isAdmin ? '新建事项后就可以分配给空间成员。' : '管理员创建事项后会显示在这里。' }}
              </p>
            </div>
            <div v-else class="work-list">
              <div class="work-row work-head">
                <span>事项 · {{ rows.length }}</span
                ><span>执行人</span><span>截止时间</span><span>进度</span>
              </div>
              <button
                class="work-row"
                v-for="item in rows"
                :key="item.task.id"
                @click="perform(() => openTask(item.task.id))"
              >
                <span
                  ><strong>{{ item.task.title }}</strong
                  ><small v-if="missing(item)" class="error">待改派</small
                  ><small v-if="drafts[item.task.id]">评论草稿</small></span
                >
                <span>{{ item.executors.map((e) => e.username).join('、') }}</span>
                <span :class="{ error: isOverdue(item) }"
                  >{{
                    item.task.dueDate ? item.task.dueDate + " 当天截止" : item.task.dueAt
                      ? new Date(item.task.dueAt).toLocaleString('zh-CN', {
                          month: 'numeric',
                          day: 'numeric',
                          hour: '2-digit',
                          minute: '2-digit',
                        })
                      : '无截止时间'
                  }}<small>{{
                    isOverdue(item)
                      ? '已逾期'
                      : !archived && item.deadlineDisplayState === 'DUE_SOON'
                        ? '即将到期'
                        : ''
                  }}</small></span
                >
                <span
                  ><span class="task-status" :class="item.task.overallStatus.toLowerCase()">{{
                    statusLabels[item.task.overallStatus]
                  }}</span
                  >
                  <small>{{ item.averageProgress == null ? '进度待填' : (weighted(item)?'加权 ':'平均 ') + item.averageProgress + '%' }}</small>
                  <progress v-if="item.averageProgress != null" max="100" :value="item.averageProgress" aria-label="平均进度"></progress>
                  <small v-if="item.executors.length > 1"
                    >{{ item.executors.filter((e) => e.status === 'COMPLETED').length }} /
                    {{ item.executors.length }} 人完成</small
                  ></span
                >
              </button>
            </div></template
          >
          <section v-else-if="tab === '成员与分工'" class="work-members">
            <h3>成员 · {{ collaboration.current.members.length }}</h3>
            <div class="member-line" v-for="m in collaboration.current.members" :key="m.id">
              <span class="member-avatar">{{ m.username.slice(0, 1).toUpperCase() }}</span
              ><strong>{{ m.username }}</strong
              ><small>{{ m.role === 'SPACE_ADMIN' ? '管理员' : m.deputy ? '副管理员' : '成员' }}</small>
              <button class="ghost-button" @click="filterBy(m.userId)">
                未完成 {{ workload(m.userId) }} · 查看分工
              </button>
              <button
                v-if="isManager && !archived && m.role==='MEMBER'" class="ghost-button" @click="setDeputy(m)">
                {{ m.deputy?'取消副管理员':'设为副管理员' }}
              </button>
              <button
                v-if="isAdmin && m.role === 'MEMBER' && m.userId!==account.account?.id && (isManager || !m.deputy)"
                class="danger-text"
                @click="removeMember(m.userId)"
              >
                移除
              </button>
            </div>
            <SuccessionPanel :key="collaboration.current.space.id" :space="collaboration.current.space" :user="account.account.id" />
            <template v-if="isAdmin"
              ><h3>邀请记录</h3>
              <p v-if="!sent.length">还没有发送过邀请。</p>
              <div v-for="inv in sent" :key="inv.id" class="member-line">
                <strong>{{ inv.inviteeUsername }}</strong
                ><small>{{ new Date(inv.createdAt).toLocaleString() }}</small
                ><span>{{ inviteStatus[inv.status] }}</span>
                <button v-if="inv.status === 'PENDING'" class="ghost-button" @click="revoke(inv)">
                  撤回
                </button>
                <button v-else-if="canResend(inv)" class="ghost-button" @click="reInvite(inv)">
                  重新邀请
                </button>
              </div></template
            >
          </section>
          <section v-else class="work-members">
            <h3>空间与成员变动</h3>
            <p>具体事项的修改和评论可在事项详情中查看。</p>
            <div v-for="event in activity" :key="event.id" class="member-line">
              <strong>{{ event.operatorUsername }}</strong
              >{{ spaceLabels[event.changeType] || '更新了空间'
              }}<small>{{ new Date(event.createdAt).toLocaleString() }}</small>
            </div>
            <p v-if="!activity.length">暂无变动</p>
          </section>
          <dialog
            v-if="collaboration.selectedTask"
            ref="detail"
            class="task-detail-card work-drawer"
            aria-label="事项详情"
            @cancel.prevent="closeTask"
          >
            <div class="drawer-inner" :inert="busy">
              <div class="drawer-feedback">
                <button class="ghost-button" @click="closeTask">关闭详情 ×</button
                ><small v-if="busy" role="status">正在保存…</small>
                <p v-if="collaboration.error" class="workspace-alert" role="alert">
                  {{ collaboration.error }}
                </p>
                <small v-if="syncNote" role="status">{{ syncNote }}</small>
                <p v-if="notice" role="status" class="saved-note">{{ notice }}</p>
              </div>
              <header>
                <div>
                  <span class="section-label">事项详情</span>
                  <h3>{{ collaboration.selectedTask.task.title }}</h3>
                </div>
                <div>
                  <RouterLink
                    v-if="isAdmin"
                    class="smart-change"
                    :to="{
                      path: '/ai',
                      query: { target: 'SHARED:' + collaboration.selectedTask.task.id },
                    }"
                    >智能更新</RouterLink
                  >
                  <button
                    v-if="isAdmin"
                    class="ghost-button"
                    type="button"
                    @click="showTaskEditor = !showTaskEditor"
                  >
                    {{ showTaskEditor ? '收起编辑' : '编辑事项' }}</button
                  ><button v-if="isAdmin" class="danger-text" type="button" @click="deleteTask">
                    删除
                  </button>
                </div>
              </header>
              <p class="task-meta">
                {{
                  collaboration.selectedTask.task.executionMode === 'MULTI' ? '多人分别完成' : '一人负责'
                }}　{{
                  collaboration.selectedTask.task.dueDate ? collaboration.selectedTask.task.dueDate + " 当天截止" : collaboration.selectedTask.task.dueAt
                    ? '截止 ' + new Date(collaboration.selectedTask.task.dueAt).toLocaleString()
                    : '无截止时间'
                }}
              </p>
              <p class="task-requirement">
                {{ collaboration.selectedTask.task.requirement || '暂无要求' }}
              </p>
              <div class="progress-summary">
                <strong>{{ weighted(collaboration.selectedTask)?'加权进度':'平均进度' }} {{ collaboration.selectedTask.averageProgress == null ? '待填' : collaboration.selectedTask.averageProgress + '%' }}</strong>
                <small v-if="weighted(collaboration.selectedTask)">各人进度乘以对应工作量，再除以总工作量。</small>
                <span>{{ collaboration.selectedTask.executors.filter(e => e.status === 'COMPLETED').length }} / {{ collaboration.selectedTask.executors.length }} 人完成</span>
                <progress v-if="collaboration.selectedTask.averageProgress != null" max="100"
                  :value="collaboration.selectedTask.averageProgress" aria-label="分工平均进度"></progress>
                <small v-else>有执行人尚未填写具体进度，暂不计算平均值。</small>
              </div>
              <div class="executor-list">
                <div v-for="executor in collaboration.selectedTask.executors" :key="executor.userId">
                  <span class="member-avatar">{{ executor.username.slice(0, 1).toUpperCase() }}</span
                  ><span
                    ><strong>{{ executor.username }}</strong>
                    <small v-if="weighted(collaboration.selectedTask)">工作量 {{ executor.workload }} · 占 {{ share(collaboration.selectedTask,executor.workload??1) }}</small
                    ><small>{{
                      !collaboration.current.members.some((m) => m.userId === executor.userId)
                        ? (executor.status === 'COMPLETED' ? '已离开 · 已完成' : '已离开 · 待改派')
                        : executor.suspended ? '已重新加入 · 待改派' : statusLabels[executor.status]
                    }} · {{ executor.progressPercent == null ? '进度待填' : executor.progressPercent + '%' }}</small></span
                  >
                </div>
              </div>
              <p v-if="archived" class="task-meta">空间已归档，仅可查看。</p>
              <p v-else-if="mine?.suspended" class="task-meta">原分工待管理员确认，暂不计入个人待办。</p>
              <div v-else-if="mine" class="personal-status">
                <ProgressSlider :key="mine.taskId" :task-id="mine.taskId" :user="mine.userId" shared :mode="mine.progressMode" :version="collaboration.selectedTask.task.version" :value="mine.progressPercent" label="我的进度" :disabled="busy" @save="updateStatus">
                  我的进度
                </ProgressSlider>
                <button v-if="mine.progressMode!=='STEPS'" class="ghost-button" :disabled="busy" @click="updateStatus(mine.status === 'COMPLETED' ? 'RESTORE' : 100)">
                  {{ mine.status === 'COMPLETED' ? '恢复原进度' : '标记完成' }}
                </button>
              </div>
              <p v-else class="task-meta">你未被分配此事项，可以在下方发表评论。</p>
              <form
                v-if="isAdmin && showTaskEditor"
                class="editor-panel"
                @submit.prevent="perform(saveTask, '事项内容已更新')"
              >
                <label>标题<input v-model.trim="editTaskForm.title" required maxlength="100" /></label
                ><label>要求<textarea v-model.trim="editTaskForm.requirement" maxlength="2000" /></label
                ><small v-if="collaboration.selectedTask.task.dueDate && editTaskForm.dueAt === originalDue">按天截止，未指定时刻。下方为提醒时间边界。</small>
                <label>截止时间<input v-model="editTaskForm.dueAt" type="datetime-local" /></label
                ><button class="primary-button">保存事项内容</button>
              </form>
              <form
                v-if="isAdmin && showTaskEditor"
                class="editor-panel"
                @submit.prevent="perform(saveAssignment, '分工已更新')"
              >
                <fieldset>
                  <legend>调整分工</legend>
                  <label
                    >执行方式<select v-model="editMode">
                      <option value="SINGLE">一人负责</option>
                      <option value="MULTI">多人分别完成</option>
                    </select></label
                  >
                  <p>{{ guidance(editMode) }}，留任成员的进度会保留。</p>
                  <p v-if="collaboration.selectedTask.executors.some(e=>e.suspended)">重新加入者默认不勾选。勾选后保存可恢复原分工和进度，未勾选则转入历史。</p>
                  <label
                    v-for="member in collaboration.current?.members"
                    :key="member.id"
                    class="check-row"
                    ><input v-model="replacementExecutors" type="checkbox" :value="member.userId" />{{
                      member.username
                    }}</label
                  >
                </fieldset>
          <fieldset v-if="replacementExecutors.length>1" class="weights">
            <legend>工作量权重</legend>
            <small>默认为 1，填写 1 至 100 的整数。比如 3 和 1 分别占 75% 和 25%。</small>
            <label v-for="id in replacementExecutors" :key="id">
              <span>{{memberName(id)}}</span>
              <input type="number" :aria-label="memberName(id)+' 工作量'" min="1" max="100" step="1" required
                :value="editWeights[id]??1" @input="editWeights[id]=($event.target as HTMLInputElement).valueAsNumber" />
            </label>
          </fieldset>
                <label>调整原因<input v-model.trim="executorReason" required maxlength="300" /></label
                ><button
                  class="ghost-button"
                  :disabled="!executorReason || invalidAssignment(editMode, replacementExecutors)"
                >
                  保存分工
                </button>
              </form>

              <TaskSteps ref="stepsPanel" :mode="mine?.progressMode" @changed="synchronize" :key="collaboration.selectedTask.task.id" shared
                :task-id="collaboration.selectedTask.task.id" :user="account.account?.id" :people="availablePeople"
                :progress="mine?.progressPercent" :manager="isAdmin" :archived="archived" :locked="busy"
                @apply="updateStatus"/>
              <section class="comments-section">
                <h4>评论与进度说明</h4>
                <div v-if="!archived" class="reply-tools">
                  <select v-model="mentionId" aria-label="提及成员" @change="mention">
                    <option value="">@ 提及成员</option>
                    <option v-for="m in collaboration.current.members.filter(m=>m.userId!==account.account?.id)" :key="m.id" :value="m.userId">{{ m.username }}</option>
                  </select>
                  <button v-if="replyTo" class="ghost-button" @click="replyTo=undefined">回复 {{ replyTo.authorUsername }} ×</button>
                </div>
                <form v-if="!archived" @submit.prevent="perform(addComment, '评论已发表')">
                  <input
                    ref="commentField" v-model="comment"
                    required
                    maxlength="2000"
                    placeholder="补充说明或同步进展…"
                  /><button :disabled="!comment.trim()">发表</button>
                </form>
                <small v-if="comment.trim()">评论未发表，在本页切换事项时会保留。</small>
                <div v-if="!collaboration.comments.length" class="quiet-empty">暂无评论</div>
                <article v-for="item in collaboration.comments" :key="item.id" :id="'comment-'+item.id" :class="{focused:item.id===route.query.comment}">
                  <span class="member-avatar">{{ item.authorUsername.slice(0, 1).toUpperCase() }}</span>
                  <div>
                    <strong>{{ item.authorUsername }}</strong>
                    <small>{{ new Date(item.createdAt).toLocaleString() }}</small>
                    <small v-if="item.replyTo">回复 {{ collaboration.comments.find(c=>c.id===item.replyTo)?.authorUsername || '原评论已不可用' }}</small>
                    <p>{{ item.content }}</p>
                    <button v-if="!archived" class="ghost-button" @click="replyTo=item;commentField?.focus()">回复</button>
                  </div>
                </article>
              </section>
              <section class="comments-section">
                <h4>重要变更记录</h4>
                <div v-if="!collaboration.changes.length" class="quiet-empty">暂无重要变更</div>
                <article v-for="item in collaboration.changes" :key="item.id">
                  <span class="member-avatar">{{ item.operatorUsername.slice(0, 1).toUpperCase() }}</span>
                  <div>
                    <strong
                      >{{ item.operatorUsername }} ·
                      {{ changeLabels[item.changeType] || item.changeType }}</strong
                    >
                    <p>变更前：{{ changeSnapshot(item.beforeJson) }}</p>
                    <p>变更后：{{ changeSnapshot(item.afterJson) }}</p>
                    <small>{{ new Date(item.createdAt).toLocaleString() }}</small>
                  </div>
                </article>
              </section>
            </div>
          </dialog></template
        >
      </section>
    </div>

    <div v-if="showSpaceForm" class="modal-backdrop">
      <section
        class="workspace-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="space-dialog-title"
      >
        <header>
          <div>
            <h2 id="space-dialog-title">{{ editingSpace ? '空间设置' : '创建共享空间' }}</h2>
          </div>
          <button class="icon-button" aria-label="关闭" type="button" @click="closeModal">×</button>
        </header>
        <p v-if="collaboration.error" role="alert" class="workspace-alert">{{ collaboration.error }}</p>
        <form v-if="!impact"
          @submit.prevent="
            perform(createSpace, editingSpace ? '已保存空间设置' : '已创建空间，可邀请成员加入。')
          "
        >
          <label
            >空间名称<input
              v-model.trim="spaceForm.name"
              required
              maxlength="100"
              placeholder="例如：课程项目组" /></label
          ><label
            >空间说明<textarea
              v-model.trim="spaceForm.description"
              maxlength="1000"
              placeholder="简单说明这个空间的协作目标"
            ></textarea>
          </label>
          <footer>
            <button class="ghost-button" type="button" @click="closeModal">取消</button
            ><button class="primary-button" :disabled="busy || !spaceForm.name">
              {{ editingSpace ? '保存修改' : '创建空间' }}
            </button>
          </footer>
        </form>
        <template v-if="editingSpace && collaboration.current">
          <p v-if="pending">请先处理进行中的管理权转让。</p>
          <template v-else-if="!impact">
            <section class="handover">
              <h3>转让管理权</h3>
              <p>接任人确认后，你将成为普通成员，届时可以退出。创建者记录保留。</p>
              <div v-if="collaboration.current.members.length > 1" class="space-actions">
                <select v-model="nominee" aria-label="选择接任人">
                  <option value="">选择接任人</option>
                  <option v-for="m in collaboration.current.members.filter(m => m.role === 'MEMBER')"
                    :value="m.userId" :key="m.userId">{{ m.username }}</option>
                </select>
                <button class="ghost-button" :disabled="busy || !nominee" @click="transfer('REQUEST')">发起转让</button>
              </div>
              <p v-else>当前只有你一人，请先邀请其他成员。</p>
            </section>
            <div class="danger-zone">
              <button class="ghost-button" :disabled="busy" @click="archiveSpace(true)">归档空间</button>
              <button class="danger-text" :disabled="busy" @click="previewDissolution">解散空间</button>
            </div>
          </template>
          <form v-else class="handover" @submit.prevent="dissolveSpace">
            <h3>解散「{{ impact.name }}」</h3>
            <p>{{ impact.memberCount }} 名成员将失去访问权限。共 {{ impact.taskCount }} 项事项，其中 {{ impact.unfinishedCount }} 项未完成。</p>
            <p class="error">普通协作数据将被清除，解散后无法恢复。</p>
            <label>输入完整空间名称确认<input v-model="typedName" autocomplete="off" required /></label>
            <div class="space-actions">
              <button type="button" class="ghost-button" @click="impact = null">取消解散</button>
              <button type="submit" class="danger-text" :disabled="busy || typedName !== impact.name">确认解散</button>
            </div>
          </form>
        </template>
      </section>
    </div>

    <div v-if="showInviteForm" class="modal-backdrop">
      <section
        class="workspace-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="invite-dialog-title"
      >
        <header>
          <div>
            <span class="section-label">成员</span>
            <h2 id="invite-dialog-title">邀请加入空间</h2>
          </div>
          <button class="icon-button" aria-label="关闭" type="button" @click="closeModal">×</button>
        </header>
        <p v-if="collaboration.error" role="alert" class="workspace-alert">{{ collaboration.error }}</p>
        <form @submit.prevent="perform(inviteMember, '已发送邀请，等待对方接受。')">
          <label
            >成员账号<input
              v-model.trim="inviteForm.inviteeAccount"
              required
              maxlength="32"
              placeholder="输入对方的系统账号" /></label
          ><label
            >邀请说明<textarea
              v-model.trim="inviteForm.message"
              maxlength="200"
              placeholder="告诉对方为什么邀请他加入"
            ></textarea>
          </label>
          <footer>
            <button class="ghost-button" type="button" @click="closeModal">取消</button
            ><button class="primary-button" :disabled="collaboration.loading">发送邀请</button>
          </footer>
        </form>
      </section>
    </div>

    <div v-if="showTaskForm" class="modal-backdrop">
      <section
        class="workspace-modal wide"
        role="dialog"
        aria-modal="true"
        aria-labelledby="task-dialog-title"
      >
        <header>
          <div>
            <span class="section-label">事项</span>
            <h2 id="task-dialog-title">创建共享事项</h2>
          </div>
          <button class="icon-button" aria-label="关闭" type="button" @click="closeModal">×</button>
        </header>
        <p v-if="collaboration.error" role="alert" class="workspace-alert">{{ collaboration.error }}</p>
        <form @submit.prevent="perform(createTask, '已创建共享事项并分配执行人。')">
          <label
            >标题<input
              v-model.trim="taskForm.title"
              required
              maxlength="100"
              placeholder="明确描述需要完成的事项" /></label
          ><label
            >要求<textarea
              v-model.trim="taskForm.requirement"
              maxlength="2000"
              placeholder="补充交付要求或注意事项"
            ></textarea>
          </label>
          <div class="form-grid">
            <label>截止时间<input v-model="taskForm.dueAt" type="datetime-local" /></label
            ><label
              >执行方式<select v-model="taskForm.executionMode">
                <option value="SINGLE">一人负责</option>
                <option value="MULTI">多人分别完成</option>
              </select></label
            >
          </div>
          <fieldset>
            <legend>执行人员 · {{ guidance(taskForm.executionMode) }}</legend>
            <div class="assignee-grid">
              <label v-for="member in collaboration.current?.members" :key="member.id"
                ><input v-model="taskForm.executorIds" type="checkbox" :value="member.userId" /><span
                  class="member-avatar"
                  >{{ member.username.slice(0, 1).toUpperCase() }}</span
                >{{ member.username }}</label
              >
            </div>
          </fieldset>
          <fieldset v-if="taskForm.executorIds.length>1" class="weights">
            <legend>工作量权重</legend>
            <small>默认为 1，填写 1 至 100 的整数。比如 3 和 1 分别占 75% 和 25%。</small>
            <label v-for="id in taskForm.executorIds" :key="id">
              <span>{{memberName(id)}}</span>
              <input type="number" :aria-label="memberName(id)+' 工作量'" min="1" max="100" step="1" required
                :value="createWeights[id]??1" @input="createWeights[id]=($event.target as HTMLInputElement).valueAsNumber" />
            </label>
          </fieldset>
          <footer>
            <button class="ghost-button" type="button" @click="closeModal">取消</button
            ><button
              class="primary-button"
              :disabled="
                busy || !taskForm.title || invalidAssignment(taskForm.executionMode, taskForm.executorIds)
              "
            >
              创建事项
            </button>
          </footer>
        </form>
      </section>
    </div>
  </main>
</template>
<style scoped>
.weights label{display:flex;flex-direction:row;align-items:center;justify-content:space-between;gap:10px;margin-top:8px;overflow-wrap:anywhere}
.weights input[type=number]{width:90px;min-width:68px}
.weights small{color:var(--muted)}

.space-welcome {max-width:640px;margin:4vh auto 0;color:var(--muted);line-height:1.8;overflow-wrap:anywhere}
.space-welcome h2,.space-welcome h3 {color:var(--ink);margin:0}
.space-welcome h3 {font-size:17px;margin-top:28px;padding-top:22px;border-top:1px solid var(--line)}
.space-welcome p {margin:8px 0 16px}
.space-welcome strong,.space-welcome a {color:var(--accent)}
.space-welcome strong {user-select:all}
@media(max-width:820px) { .space-welcome {margin:0} }
.space-state,.progress-summary,.personal-status {display:flex;align-items:center;flex-wrap:wrap;gap:12px;margin-block:16px;padding:14px;background:var(--wash);border-radius:8px;font-size:14px}
.space-state span,.personal-status .private-progress {flex:1 1 180px;min-width:0}
.handover {border-top:1px solid var(--line);margin-top:20px;padding-top:16px;font-size:14px;line-height:1.6}
.handover h3 {margin:0}
.handover select {flex:1;min-width:0;max-width:100%}
.progress-summary {justify-content:space-between}
progress {display:block;width:100%;height:8px;accent-color:var(--accent);margin-top:4px}
.work-row progress {max-width:100px}
.mobile-switch{display:none}
.reply-tools{display:flex;gap:8px;align-items:center;flex-wrap:wrap;margin:12px 0}
.reply-tools select{width:auto;max-width:100%}
.focused{background:var(--wash);outline:2px solid var(--accent)}
.member-line{flex-wrap:wrap}
@media(max-width:820px){
 .mobile-switch{display:flex;align-items:center;gap:8px;width:100%;font-size:13px;text-align:left}
 .mobile-switch strong{flex:1;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}
 .mobile-switch span{color:var(--accent)}
 .team-layout .space-sidebar:not(.expanded){display:none}
 .team-layout .space-sidebar.expanded .space-list{max-height:38vh}
 .invitation-panel{max-height:32vh;overflow:auto}
 .team-layout .space-header{gap:8px}
 .team-layout .space-title-line h2{font-size:20px}
}
</style>
