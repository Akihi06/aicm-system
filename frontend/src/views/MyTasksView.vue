<script setup lang="ts">
import { createOnce } from '../api/createOnce'
const saveOnce = createOnce()
import ProgressEditor from '../components/ProgressEditor.vue'
import { confirmProgress, progressInput } from './progress'
import type { ProgressMode, ProgressChange } from '../api/privateTasks'
import ProgressSlider from '../components/ProgressSlider.vue'
import { computed, watch, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useAccountStore } from '../stores/account'
import { usePrivateTasksStore } from '../stores/privateTasks'
import TaskSteps from '../components/TaskSteps.vue'
import TaskCalendar from '../components/TaskCalendar.vue'
import {day} from '../domain/taskFilters'
import { setStar, importStars, privateDetail, type MyTask } from '../api/privateTasks'

import { useRoute, onBeforeRouteLeave } from 'vue-router'
import { confirmAction } from './confirmAction'
import { agendaGroups, matchesView, views, type TaskView } from '../domain/taskFilters'
const account = useAccountStore()
const tasks = usePrivateTasksStore()
const modeDraft=ref<ProgressMode>('MANUAL')
const percentDraft=ref(0)
function progressChanged(){
  const item=editing.value
  return modeDraft.value!==(item?.progressMode??'MANUAL') ||
    (modeDraft.value!=='STEPS' && percentDraft.value!==(item?.progressPercent??0))
}
const showCreate = ref(false)
const deadlineError = ref('')
watch(showCreate, () => { deadlineError.value = '' })
const editing = ref<MyTask | null>(null)
const form = reactive({ title: '', requirement: '', dueAt: '' })
const source = ref('')
const view = ref<TaskView>(tasks.filters.status ? 'all' : 'pending')
const filterOpen = ref(Boolean(tasks.filters.status || tasks.filters.dueFrom || tasks.filters.dueTo))
const now = ref(Date.now())
const notice = ref('')
const statusLabels = { NOT_STARTED: '未开始', IN_PROGRESS: '进行中', COMPLETED: '已完成' }
const invalidDates = computed(() => tasks.filters.dueTo && tasks.filters.dueFrom > tasks.filters.dueTo)
const counts = computed(() =>
  Object.keys(views).map((key) => {
    const id = key as TaskView
    return {
      id,
      label: views[id],
      total: tasks.pageInfo?.counts[id] ?? null,
    }
  }),
)
const route = useRoute()
const sortOrder = ref('due')
const undo = ref<MyTask>()
const expanded = ref('')
const menu = ref('')
function closeOutside(event: Event) {
  if (!(event.target instanceof Element && event.target.closest('.task-options'))) menu.value = ''
}
function dismissMenu(event: KeyboardEvent) {
  if (!menu.value) return
  menu.value = ''
  ;(event.currentTarget as HTMLElement).querySelector('button')?.focus()
}
function toggleDone(task: MyTask, input: HTMLInputElement) {
  const done = task.status === 'COMPLETED'
  input.checked = done
  return setProgress(task, done ? 'RESTORE' : 100)
}
const stars=computed(()=>tasks.pageInfo?.starred ?? [])
const calendar=ref(''),selectedDay=ref('')
function moveCalendar(month:string) {
  calendar.value=month
  selectedDay.value=''
}
const starring=ref(false)
async function star(task:MyTask) {
  if(starring.value)return
  starring.value=true
  try{
    await setStar(task.id,!stars.value.includes(task.id))
    await tasks.refreshAfterSave()
  }catch(e){notice.value=(e as Error).message}
  finally{starring.value=false}
}
async function migrateStars(){
  if(!account.account)return
  const key='aicm-important-'+account.account.id
  try {
    const stored=JSON.parse(localStorage.getItem(key)||'[]')
    if(!Array.isArray(stored) || !stored.length)return
    const ids=stored.filter(x=>typeof x==='string' && /^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i.test(x))
    for(let i=0;i<ids.length;i+=500)await importStars(ids.slice(i,i+500))
    localStorage.removeItem(key)
  } catch {notice.value='本机星标暂未同步，重新进入后会重试。'}
}
const soon = computed(() => tasks.pageInfo?.counts.soon ?? 0)
const nearest = computed(() => tasks.pageInfo?.nearest)
const showSoon = ref(false)
const page = computed(() => tasks.pageInfo?.page ?? 1)
const pageSize = 20
const total = computed(() => tasks.pageInfo?.total ?? 0)
const pages = computed(() => Math.ceil(total.value / pageSize))
const parameters = computed(() => ({
  ...tasks.filters, dueFrom: tasks.filters.dueFrom || undefined, dueTo: tasks.filters.dueTo || undefined,
  view: showSoon.value ? 'soon' : view.value, source: source.value, sort: sortOrder.value,
  stars: [], calendarMonth:calendar.value||undefined, selectedDay:selectedDay.value||undefined,
}))
let delay: number
let mounted = false
async function changePage(next: number, scroll = false) {
  if (invalidDates.value || !mounted) return
  if (tasks.loading) {
    clearTimeout(delay)
    delay = window.setTimeout(() => void changePage(next, scroll), 150)
    return
  }
  menu.value = expanded.value = ''
  tasks.query = { ...parameters.value, page: next, size: pageSize }
  try {
    await tasks.load()
    if (scroll) document.querySelector('.task-views')?.scrollIntoView({ block: 'start' })
  } catch { /* The store shows the error. */ }
}
watch(parameters, filters => {
  tasks.resetPage({ ...filters, page: 1, size: pageSize })
  if (!mounted) return
  clearTimeout(delay)
  delay = window.setTimeout(() => void changePage(1), 180)
}, { immediate: true, flush: 'sync' })
function dueSoon() {
  reset()
  showSoon.value = true
}
async function setProgress(task: MyTask, input:ProgressChange) {
  if (tasks.loading) return
  let value
  try { value=await confirmProgress(input,task.id,task.source==='SHARED',account.account?.id) }
  catch {tasks.error='暂时无法核对子任务，请重试。';return}
  if(value===null) return
  const completed=input===100 || (typeof input==='object' && input.progressPercent===100)
  await perform(
    async () => {
      if (task.source === 'PRIVATE') await tasks.progress(task, value)
      else await tasks.sharedProgress(task, value, account.account!.id)
      if (!tasks.error && completed && task.progressPercent!==100 && (typeof input!=='object' || !input.progressMode || input.progressMode===task.progressMode)) undo.value = task
    },
    task.title +
      ' · ' +
      (typeof value === 'number' ? '进度已更新至 ' + value + '%' : value==='RESTORE'?'已恢复完成前的进度':'我的进度已更新'),
  )
}
function dismissUndo() {
  undo.value = undefined
  notice.value = ''
}
async function restore() {
  const old = undo.value
  if (!old) return
  const current: MyTask = { ...old, status: 'COMPLETED', progressPercent: 100,
    personalVersion: old.personalVersion == null ? undefined : old.personalVersion + 1,
    version: old.version == null ? undefined : old.version + 1 }
  await setProgress(current, 'RESTORE')
}
const visible = computed(() => tasks.items)
const groups = computed(() =>
  sortOrder.value === 'due'
    ? agendaGroups(visible.value, now.value)
    : [{ label: sortOrder.value === 'created' ? '最近创建' : '星标优先', rows: visible.value }],
)
const displayDate = (value: string, clock = false) =>
  new Date(value).toLocaleString('zh-CN', {
    timeZone: 'Asia/Shanghai',
    ...(clock
      ? { hour: '2-digit', minute: '2-digit' }
      : {
          month: '2-digit',
          day: '2-digit',
          year:
            new Date(value).getFullYear() === new Date(now.value).getFullYear() ? undefined : 'numeric',
        }),
  })
const filterCount = computed(
  () =>
    [source.value, tasks.filters.status, tasks.filters.dueFrom, tasks.filters.dueTo].filter(Boolean)
      .length,
)
function reset() {
  moveCalendar('')
  showSoon.value = false
  view.value = 'all'
  source.value = ''
  Object.assign(tasks.filters, { keyword: '', status: '', dueFrom: '', dueTo: '' })
}
function chooseViewKeepStatus() {
  showSoon.value = false
  view.value = 'all'
}
function chooseView(id: TaskView) {
  showSoon.value = false
  view.value = id
  tasks.filters.status = ''
  notice.value = ''
}
let timer: number
function changed() {
  const item = editing.value
  return progressChanged() || form.title !== (item?.title || '') || form.requirement !== (item?.requirement || '') ||
    form.dueAt !== (item ? localMinute(item.dueAt) : '')
}
async function closeEditor(){
  if (!tasks.loading && (!changed() || await confirmAction('放弃本次编辑？','未保存的内容会丢失。','放弃编辑')))
    showCreate.value=false
}
function warnEdit(event: BeforeUnloadEvent) {
  if(showCreate.value && changed()) {
    event.preventDefault()
    event.returnValue = ''
  }
}
onMounted(() => window.addEventListener('beforeunload',warnEdit))
onUnmounted(() => window.removeEventListener('beforeunload',warnEdit))
onBeforeRouteLeave(
  () =>
    !account.account ||
    !showCreate.value ||
    !changed() ||
    confirmAction('离开事项编辑？', '未保存的内容会丢失。', '放弃编辑'),
)
let disposed=false
onMounted(async () => {
  document.addEventListener('click', closeOutside)
  document.addEventListener('focusin', closeOutside)
  await migrateStars()
  if(disposed)return
  if (route.query.view === 'pending') {
    reset()
    chooseView('pending')
  }
  if (route.query.create === '1') openCreate()
  mounted = true
  timer = window.setInterval(() => {
    now.value = Date.now()
    if (!document.hidden && tasks.pageInfo && !tasks.loading && !showCreate.value && !tasks.error)
      void tasks.fetchPage(true).catch(() => undefined)
  }, 10000)
  if (account.account)
    void changePage(1).then(async () => {
      if (typeof route.query.edit !== 'string' || tasks.error || !mounted) return
      try {
        const task = await privateDetail(route.query.edit)
        if (mounted) openEdit({ ...task, source: 'PRIVATE', deadlineState: 'ACTIVE' })
      } catch { notice.value = '该事项已不可用。' }
    })
})
onUnmounted(() => {
  document.removeEventListener('click', closeOutside)
  document.removeEventListener('focusin', closeOutside)
  disposed=true
  mounted = false
  clearInterval(timer)
  clearTimeout(delay)
  tasks.revision++
})
async function perform(action: () => Promise<void>, success: string) {
  if (tasks.loading) return
  notice.value = ''
  undo.value = undefined
  try {
    await action()
    notice.value = success
  } catch {
    /* The store exposes the error in the active form or list. */
  }
}

function resetForm() {
  modeDraft.value='MANUAL'
  percentDraft.value=0
  form.title = ''
  form.requirement = ''
  form.dueAt = ''
}
function openCreate() {
  editing.value = null
  resetForm()
  showCreate.value = true
}
const latest = ref<MyTask>()
async function compareLatest() {
  if (!editing.value) return
  try {
    latest.value = { ...await privateDetail(editing.value.id), source: 'PRIVATE', deadlineState: 'ACTIVE' }
  } catch { deadlineError.value = '暂时无法读取最新版，请保留输入并重试。' }
}
function mergeLatest() {
  const old = editing.value, current = latest.value
  if (!old || !current) return
  if (form.title === old.title) form.title = current.title
  if (form.requirement === (old.requirement || '')) form.requirement = current.requirement || ''
  if (form.dueAt === localMinute(old.dueAt)) form.dueAt = localMinute(current.dueAt)
  if (!progressChanged()) {
    percentDraft.value = current.progressPercent ?? 0
    modeDraft.value = current.progressMode ?? 'MANUAL'
  }
  editing.value = current
  latest.value = undefined
  tasks.error = ''
  deadlineError.value = '已合并未修改的字段，请核对自己的修改后再保存。'
}
function openEdit(task: MyTask) {
  latest.value = undefined
  menu.value = ''
  editing.value = task
  modeDraft.value=task.progressMode??'MANUAL'
  percentDraft.value=task.progressPercent??0
  form.title = task.title
  form.requirement = task.requirement || ''
  form.dueAt = localMinute(task.dueAt)
  showCreate.value = true
}
function localMinute(date?: string | null) {
  return date
    ? new Date(Date.parse(date) - new Date(date).getTimezoneOffset() * 60000)
        .toISOString()
        .slice(0, 16)
    : ''
}
async function submit() {
  if (!form.title || tasks.loading) return
  let update=progressInput(modeDraft.value,percentDraft.value)
  if(editing.value && progressChanged()){
    try {
      const confirmed=await confirmProgress(update,editing.value.id)
      if(confirmed===null) return
      if(typeof confirmed==='object') update=confirmed
    }catch{deadlineError.value='暂时无法核对子任务，请重试。';return}
  }
  deadlineError.value = ''
  await perform(
    async () => {
      const unchanged = editing.value && localMinute(editing.value.dueAt) === form.dueAt
      const dueAt = unchanged ? editing.value?.dueAt ?? undefined
        : form.dueAt ? new Date(form.dueAt).toISOString() : undefined
      if (!unchanged && dueAt && Date.parse(dueAt) < Date.now()) {
        deadlineError.value = '截止时间已过，请改为将来的时间或清空截止时间。'
        throw new Error(deadlineError.value)
      }
      if (editing.value)
        await tasks.update(editing.value, {
          ...(progressChanged()?update:{}),
          title: form.title,
          requirement: form.requirement,
          clearRequirement: !form.requirement,
          dueAt,
          clearDueAt: !form.dueAt,
        })
      else await tasks.create({ ...update, title: form.title, requirement: form.requirement || undefined, dueAt }, saveOnce)
      if (!editing.value) {
        reset()
        clearTimeout(delay)
        await changePage(1)
      }
      showCreate.value = false
      resetForm()
    },
    editing.value ? '事项已更新' : '已创建私人事项',
  )
}
async function remove(task: MyTask) {
  menu.value = ''
  if (await confirmAction('删除私人事项？', '“' + task.title + '”将被永久删除。', '确认删除'))
    await perform(() => tasks.remove(task), '已删除私人事项')
}
function dateLabel(value?: string) {
  return value
    ? new Date(value).toLocaleString('zh-CN', {
        month: 'numeric',
        day: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
      })
    : '无截止时间'
}
</script>

<template>
  <main class="workspace-shell my-tasks-page">
    <p v-if="tasks.error && !showCreate" class="workspace-alert" role="alert">
      {{ tasks.error }}
      <button class="ghost-button" @click="perform(() => tasks.load(), '')">重新加载</button>
    </p>
    <section v-if="!account.account" class="workspace-login-state">
      <div>
        <span class="empty-icon">↗</span>
        <h1>登录后查看你的事项</h1>
        <p>私人安排和团队分工会汇总在一个清单中。</p>
        <RouterLink class="primary-link" to="/account">前往登录</RouterLink>
      </div>
    </section>
    <template v-else>
      <section class="tasks-hero">
        <div>
          <h1>我的事项</h1>
        </div>
        <div class="hero-actions">
          <button class="ghost-button" type="button" :aria-pressed="!!calendar"
            @click="moveCalendar(calendar?'':day(now).slice(0,8)+'01')">{{calendar?'返回列表':'截止日历'}}</button>
          <RouterLink class="ghost-button" to="/ai">智能录入</RouterLink
          ><button class="primary-button" type="button" @click="openCreate">＋ 新建私人事项</button>
        </div>
      </section>
      <section class="tasks-content">
        <div v-if="soon || showSoon" role="status" class="due-strip">
          <div><strong>{{ soon }} 项将在 24 小时内截止</strong><span v-if="nearest"
            >　最近截止 · {{ nearest.dueDate || dateLabel(nearest.dueAt) }}　{{ nearest.title }}</span></div>
          <button class="ghost-button" @click="showSoon ? reset() : dueSoon()">
            {{ showSoon ? '返回全部' : '查看临期' }}
          </button>
        </div>
        <nav class="task-views" aria-label="按进度和截止时间查看">
          <button
            v-for="tab in counts"
            :key="tab.id"
            :aria-pressed="!showSoon && view === tab.id"
            @click="chooseView(tab.id)"
          >
            {{ tab.label }}
            <span :class="{ late: tab.id === 'overdue' && (tab.total ?? 0) > 0 }">{{ tab.total ?? '—' }}</span>
          </button>
        </nav>
        <div class="task-filter-bar">
          <label class="task-search"
            ><input
              type="search"
              aria-label="搜索事项"
              v-model="tasks.filters.keyword"
              placeholder="搜索标题、要求或空间"
          /></label>
          <select class="compact-select" aria-label="事项排序" v-model="sortOrder">
            <option value="due">截止时间优先</option>
            <option value="created">最近创建优先</option>
            <option value="important">星标优先</option>
          </select>
          <button
            class="ghost-button"
            type="button"
            :aria-expanded="filterOpen"
            @click="filterOpen = !filterOpen"
          >
            {{ filterOpen ? '收起筛选' : '筛选' }}{{ filterCount ? ' (' + filterCount + ')' : '' }}
          </button>
          <button
            class="ghost-button"
            v-if="showSoon || filterCount || tasks.filters.keyword"
            @click="reset"
          >
            重置
          </button>
        </div>
        <div v-if="filterOpen" class="task-filter-panel">
          <label
            >来源<select v-model="source">
              <option value="">全部来源</option>
              <option value="PRIVATE">私人事项</option>
              <option value="SHARED">共享分工</option>
            </select></label
          >
          <label
            >状态<select v-model="tasks.filters.status" @change="chooseViewKeepStatus()">
              <option value="">全部状态</option>
              <option value="NOT_STARTED">未开始</option>
              <option value="IN_PROGRESS">进行中</option>
              <option value="COMPLETED">已完成</option>
            </select></label
          >
          <label>截止日期从<input v-model="tasks.filters.dueFrom" type="date" /></label
          ><label>至<input v-model="tasks.filters.dueTo" type="date" /></label>
        </div>
        <TaskCalendar v-if="calendar" :month="calendar" :selected="selectedDay" :now="now"
          :counts="tasks.pageInfo?.days||{}" @move="moveCalendar" @select="selectedDay=$event" />
        <p v-if="notice" class="saved-note" :class="{ 'undo-bar': !!undo }" role="status">
          {{ notice }} <button v-if="undo" class="ghost-button" @click="restore">撤销完成</button
          ><button v-if="undo" class="ghost-button" aria-label="关闭完成提示" @click="dismissUndo">
            ×
          </button>
        </p>
        <p v-if="invalidDates" class="workspace-alert" role="alert">结束日期不能早于开始日期。</p>
        <p v-else-if="!tasks.pageInfo && !tasks.error" role="status">正在加载事项…</p>
        <div v-else-if="!visible.length && !tasks.error" class="task-empty">
          <template v-if="tasks.pageInfo?.counts.all"
            ><h3>{{ view === 'pending' && counts.find(c => c.id === 'pending')?.total === 0 ? '你的待办已全部完成' : '当前条件下没有事项' }}</h3>
            <button @click="reset">查看全部事项</button></template
          >
          <template v-else
            ><h3>还没有事项</h3>
            <p>新建一项私人安排，或到共享空间接受邀请。</p>
            <RouterLink to="/collaboration">查看共享空间</RouterLink></template
          >
        </div>
        <div v-else class="my-task-list">
          <template v-for="group in groups" :key="group.label">
            <h2 class="agenda-title" :class="{ late: group.label === '已逾期' }">
              {{ group.label }}<small>{{ pages > 1 ? '本页 ' : '' }}{{ group.rows.length }} 项</small>
            </h2>
            <article v-for="task in group.rows" :key="`${task.source}-${task.id}`" class="my-task-row">
              <label class="done-check" :title="task.progressMode==='STEPS'?'由子任务自动计算':task.status === 'COMPLETED' ? '恢复原进度' : '标记完成'">
                <input type="checkbox" :checked="task.status === 'COMPLETED'" :disabled="tasks.loading || task.progressMode==='STEPS'"
                  :aria-label="(task.status === 'COMPLETED' ? '恢复原进度 ' : '完成 ') + task.title"
                  @change="toggleDone(task, $event.target as HTMLInputElement)" />
              </label>
              <div class="my-task-copy">
                <h3>
                  <button class="task-title" v-if="task.source === 'PRIVATE'"
                    :aria-expanded="expanded === task.id" @click="expanded = expanded === task.id ? '' : task.id"
                    >{{ task.title }}</button>
                  <RouterLink v-else class="task-title"
                    :to="{ path: '/collaboration', query: { space: task.spaceId, task: task.id } }"
                    >{{ task.title }}</RouterLink>
                  <button type="button" class="star-item" title="星标随账号同步" :disabled="starring || tasks.loading"
                    :aria-label="'星标 ' + task.title" :aria-pressed="stars.includes(task.id)"
                    @click="star(task)">{{ stars.includes(task.id) ? '★' : '☆' }}</button>
                </h3>
                <footer>
                  <time v-if="task.dueAt" :class="{ late: matchesView(task, 'overdue', now) }"
                    :datetime="task.dueAt">{{ task.dueDate ? task.dueDate + ' 当天截止' : displayDate(task.dueAt) + ' ' + displayDate(task.dueAt, true) + ' 截止' }}</time>
                  <span v-else>无截止时间</span>
                  <span>{{ task.source === 'PRIVATE' ? '私人事项' : task.spaceName }}</span>
                  <span v-if="matchesView(task, 'overdue', now) && sortOrder !== 'due'" class="late">已逾期</span>
                  <span v-else-if="task.deadlineState === 'DUE_SOON'" class="near-due">24 小时内截止</span>
                  <span v-if="task.teamSize && task.teamSize > 1" class="team-count">
                    {{ task.status === 'COMPLETED' ? '我已完成 · ' : '' }}团队 {{ task.teamDone }}/{{ task.teamSize }} 人完成
                  </span>
                </footer>
              </div>
              <ProgressSlider :task-id="task.id" :user="account.account?.id" :shared="task.source==='SHARED'"
                :mode="task.progressMode" :version="task.personalVersion??task.version" :value="task.progressPercent" :label="task.title + '进度'"
                :disabled="tasks.loading" @save="setProgress(task, $event)">
                {{ task.source === 'SHARED' ? '我的进度' : statusLabels[task.status] }}
              </ProgressSlider>
              <div v-if="task.source === 'PRIVATE'" class="task-options" @keydown.esc="dismissMenu">
                <button class="more-toggle" :aria-label="'更多操作 ' + task.title" :aria-expanded="menu === task.id"
                  title="更多操作" @click="menu = menu === task.id ? '' : task.id">•••</button>
                <div v-if="menu === task.id" class="option-list">
                  <button @click="openEdit(task)">编辑事项</button>
                  <RouterLink :to="{ path: '/ai', query: { target: 'PRIVATE:' + task.id } }">智能更新</RouterLink>
                  <button class="danger-text" @click="remove(task)">删除事项</button>
                </div>
              </div>
              <RouterLink v-else class="open-shared" :aria-label="'查看分工 ' + task.title"
                :to="{ path: '/collaboration', query: { space: task.spaceId, task: task.id } }">查看分工</RouterLink>
              <div v-if="task.source === 'PRIVATE' && expanded === task.id" class="task-extra">
                <TaskSteps :task-id="task.id" :mode="task.progressMode" @changed="task.progressMode==='STEPS' && tasks.refreshAfterSave()" :progress="task.progressPercent" :locked="tasks.loading"
                  @apply="setProgress(task,$event)" />
                <p>{{ task.requirement || '没有补充要求。' }}</p>
                <button @click="openEdit(task)">编辑事项</button>
                <RouterLink :to="{ path: '/ai', query: { target: 'PRIVATE:' + task.id } }">智能更新</RouterLink>
              </div>
            </article></template
          >
        </div>
        <nav v-if="pages > 1 && !invalidDates" class="task-pager" aria-label="事项分页">
          <span>共 {{ total }} 项</span>
          <button class="ghost-button" :disabled="tasks.loading || page <= 1" @click="changePage(page - 1, true)">上一页</button>
          <span aria-live="polite">{{ page }} / {{ pages }}</span>
          <button class="ghost-button" :disabled="tasks.loading || page >= pages" @click="changePage(page + 1, true)">下一页</button>
        </nav>
      </section>
    </template>
    <div v-if="showCreate" class="modal-backdrop" @keydown.esc="closeEditor">
      <section class="workspace-modal" role="dialog" aria-modal="true">
        <header>
          <div>
            <span class="section-label">私人事项</span>
            <h2>{{ editing ? '编辑事项' : '新建事项' }}</h2>
          </div>
          <button class="icon-button" type="button" aria-label="关闭" @click="closeEditor">×</button>
        </header>
        <form @submit.prevent="submit">
          <p v-if="deadlineError || tasks.error" role="alert" class="workspace-alert">{{ deadlineError || tasks.error }}</p>
          <div v-if="editing && tasks.error.includes('已被其他操作更新')">
            <button type="button" class="ghost-button" @click="compareLatest">查看最新版</button>
            <div v-if="latest" style="overflow-wrap:anywhere">
              <strong>最新版 · {{ latest.title }}</strong>
              <p>{{ latest.requirement || '无要求' }} · {{ latest.dueDate || (latest.dueAt ? new Date(latest.dueAt).toLocaleString() : '无截止时间') }} · {{ latest.progressPercent ?? 0 }}%</p>
              <button type="button" class="ghost-button" @click="mergeLatest">保留我的改动，合并其余字段</button>
            </div>
          </div>
          <label
            >标题<input
              v-model.trim="form.title"
              required
              maxlength="100"
              placeholder="需要完成什么？" /></label
          ><label
            >要求<textarea
              v-model.trim="form.requirement"
              maxlength="2000"
              placeholder="补充交付标准、资料或注意事项"
            ></textarea></label
          ><small v-if="editing?.dueDate && form.dueAt === localMinute(editing.dueAt)">原通知为 {{ editing.dueDate }} 当天截止。下方显示按天提醒的时间边界，保持不变即可保留日期。</small>
          <label>截止时间<input v-model="form.dueAt" type="datetime-local" @input="deadlineError = ''" /></label>
          <ProgressEditor v-model:mode="modeDraft" v-model:percent="percentDraft" :task-id="editing?.id"/>
          <footer>
            <button class="ghost-button" type="button" @click="closeEditor">取消</button
            ><button class="primary-button" :disabled="tasks.loading || !form.title">
              {{ editing ? '保存修改' : '创建事项' }}
            </button>
          </footer>
        </form>
      </section>
    </div>
  </main>
</template>
<style scoped>
.task-pager { display:flex; justify-content:center; align-items:center; flex-wrap:wrap; gap:12px; padding:20px 0; color:var(--muted); font-size:14px; }
</style>
