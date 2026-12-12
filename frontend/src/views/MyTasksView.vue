<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useAccountStore } from '../stores/account'
import { usePrivateTasksStore } from '../stores/privateTasks'
import type { MyTask } from '../api/privateTasks'

const account = useAccountStore()
const tasks = usePrivateTasksStore()
const showCreate = ref(false)
const editing = ref<MyTask | null>(null)
const form = reactive({ title: '', requirement: '', dueAt: '' })
const filterOpen = ref(false)
const statusLabels = { NOT_STARTED: '未开始', IN_PROGRESS: '进行中', COMPLETED: '已完成' }
const visibleCount = computed(() => tasks.items.length)

onMounted(async () => { await account.restore(); if (account.account) await tasks.load() })
function resetForm() { form.title = ''; form.requirement = ''; form.dueAt = '' }
function openCreate() { editing.value = null; resetForm(); showCreate.value = true }
function openEdit(task: MyTask) { editing.value = task; form.title = task.title; form.requirement = task.requirement || ''; form.dueAt = task.dueAt?.slice(0, 16) || ''; showCreate.value = true }
async function submit() {
  const dueAt = form.dueAt ? new Date(form.dueAt).toISOString() : undefined
  if (editing.value) await tasks.update(editing.value, { title: form.title, requirement: form.requirement, clearRequirement: !form.requirement, dueAt, clearDueAt: !form.dueAt })
  else await tasks.create({ title: form.title, requirement: form.requirement || undefined, dueAt })
  showCreate.value = false; resetForm()
}
async function remove(task: MyTask) { if (window.confirm(`确定删除“${task.title}”吗？此操作不可撤销。`)) await tasks.remove(task) }
function dateLabel(value?: string) { return value ? new Date(value).toLocaleString('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' }) : '无截止时间' }
</script>

<template>
  <main class="workspace-shell my-tasks-page">
    <header class="workspace-topbar"><RouterLink class="workspace-brand" to="/">AICM</RouterLink><nav class="product-nav"><RouterLink class="active" to="/tasks">我的事项</RouterLink><RouterLink to="/collaboration">共享协作</RouterLink><RouterLink to="/ai">AI 助手</RouterLink><RouterLink to="/governance">举报与申诉</RouterLink></nav><div class="workspace-account"><span v-if="account.account">{{ account.account.username }}</span><button v-if="account.account" class="ghost-button" type="button" @click="account.logout">退出</button></div></header>
    <p v-if="tasks.error" class="workspace-alert" role="alert">{{ tasks.error }}</p>
    <section v-if="!account.account" class="workspace-login-state"><div><span class="empty-icon">↗</span><h1>登录后查看你的事项</h1><p>私人安排和团队分工会汇总在一个清单中。</p><RouterLink class="primary-link" to="/account">前往登录</RouterLink></div></section>
    <template v-else>
      <section class="tasks-hero"><div><p class="product-kicker">MY WORK</p><h1>我的事项</h1><p>把自己的安排和团队分工放在一起，今天该做什么一目了然。</p></div><button class="primary-button" type="button" @click="openCreate">＋ 新建私人事项</button></section>
      <section class="task-summary-strip" aria-label="事项概览"><article><strong>{{ visibleCount }}</strong><span>当前显示</span></article><article><strong>{{ tasks.privateCount }}</strong><span>私人事项</span></article><article><strong>{{ tasks.sharedCount }}</strong><span>共享分工</span></article><article><strong>{{ tasks.completedCount }}</strong><span>已经完成</span></article></section>
      <section class="tasks-content">
        <div class="task-filter-bar"><label class="task-search"><span>⌕</span><input v-model="tasks.filters.keyword" placeholder="搜索标题或要求" @keyup.enter="tasks.load"></label><button class="ghost-button" type="button" @click="filterOpen = !filterOpen">筛选{{ filterOpen ? '收起' : '' }}</button><button class="primary-button compact" type="button" :disabled="tasks.loading" @click="tasks.load">查询</button></div>
        <div v-if="filterOpen" class="task-filter-panel"><label>状态<select v-model="tasks.filters.status"><option value="">全部状态</option><option value="NOT_STARTED">未开始</option><option value="IN_PROGRESS">进行中</option><option value="COMPLETED">已完成</option></select></label><label>从<input v-model="tasks.filters.dueFrom" type="date"></label><label>到<input v-model="tasks.filters.dueTo" type="date"></label></div>
        <div v-if="!tasks.loading && !tasks.items.length" class="task-empty"><div class="empty-illustration">✓</div><h3>当前没有符合条件的事项</h3><p>新建一项私人安排，或者到共享空间接受团队分工。</p><button type="button" @click="openCreate">新建事项</button></div>
        <div v-else class="my-task-list"><article v-for="task in tasks.items" :key="`${task.source}-${task.id}`" class="my-task-row"><div class="task-source-mark" :class="task.source.toLowerCase()">{{ task.source === 'PRIVATE' ? '私' : '共' }}</div><div class="my-task-copy"><div><span class="task-status" :class="task.status.toLowerCase()">{{ statusLabels[task.status] }}</span><span v-if="task.deadlineState === 'OVERDUE'" class="deadline overdue">已逾期</span></div><h2>{{ task.title }}</h2><p>{{ task.requirement || '暂无补充要求' }}</p><footer><span>{{ task.source === 'PRIVATE' ? '私人事项' : task.spaceName }}</span><span>截止：{{ dateLabel(task.dueAt) }}</span></footer></div><div v-if="task.source === 'PRIVATE'" class="private-progress"><div><span>完成进度</span><strong>{{ task.progressPercent }}%</strong></div><input :value="task.progressPercent" type="range" min="0" max="100" step="10" :aria-label="`${task.title}进度`" @change="tasks.progress(task, Number(($event.target as HTMLInputElement).value))"><div class="row-actions"><button class="ghost-button" type="button" @click="openEdit(task)">编辑</button><button class="danger-text" type="button" @click="remove(task)">删除</button></div></div><div v-else class="shared-task-action"><RouterLink class="ghost-button" to="/collaboration">前往空间</RouterLink></div></article></div>
      </section>
    </template>
    <div v-if="showCreate" class="modal-backdrop" @click.self="showCreate = false"><section class="workspace-modal" role="dialog" aria-modal="true"><header><div><span class="section-label">私人事项</span><h2>{{ editing ? '编辑事项' : '新建事项' }}</h2></div><button class="icon-button" type="button" @click="showCreate = false">×</button></header><form @submit.prevent="submit"><label>标题<input v-model.trim="form.title" required maxlength="100" placeholder="需要完成什么？"></label><label>要求<textarea v-model.trim="form.requirement" maxlength="2000" placeholder="补充交付标准、资料或注意事项"></textarea></label><label>截止时间<input v-model="form.dueAt" type="datetime-local"></label><footer><button class="ghost-button" type="button" @click="showCreate = false">取消</button><button class="primary-button" :disabled="tasks.loading">{{ editing ? '保存修改' : '创建事项' }}</button></footer></form></section></div>
  </main>
</template>
