<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import * as api from '../api/governance'
import { confirmAction } from './confirmAction'

const admins = ref<api.AdminAccount[]>([])
const feedback = ref('')
const invitations = ref<api.AdminInvitation[]>([])
const issued = ref<api.IssuedInvitation | null>(null)
const busy = ref(false)
const error = ref('')
const copyStatus = ref('')
const labels = { ACTIVE: '待使用', USED: '已使用', EXPIRED: '已过期', REVOKED: '已撤销' }
const format = (value: string) => new Date(value).toLocaleString('zh-CN', { hour12: false })

async function refresh(action?: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await action?.()
    const [accounts, records] = await Promise.all([api.listAdmins(), api.listAdminInvitations()])
    admins.value = accounts
    invitations.value = records
    if (!invitations.value.some(i => i.id === issued.value?.id && i.status === 'ACTIVE')) {
      issued.value = null
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '操作失败，请刷新记录。'
  } finally {
    busy.value = false
  }
}

async function change(item: api.AdminAccount, action: '启用' | '禁用' | '删除') {
  const messages = {
    启用: '该管理员可重新登录，继续审核举报和处理申诉。',
    禁用: '现有登录将失效。重新启用前，该管理员无法登录。',
    删除: '账号将永久停用，无法恢复或重新注册同名账号。历史审核记录会保留。',
  }
  if (busy.value || item.superAdmin) return
  if (!await confirmAction(action + '管理员「' + item.username + '」？', messages[action], action)) return
  await refresh(async () => {
    feedback.value = ''
    if (action === '删除') await api.deleteAdmin(item.id)
    else await api.setAdminEnabled(item.id, action === '启用')
    feedback.value = '已' + action + '管理员「' + item.username + '」'
  })
}

function issue() {
  return refresh(async () => {
    issued.value = await api.issueAdminInvitation()
    copyStatus.value = ''
  })
}

async function revoke(id: string) {
  if (!await confirmAction('撤销邀请 ' + id.slice(0, 8) + '？', '撤销后，对方将无法用此码注册。', '撤销邀请')) return
  await refresh(async () => {
    await api.revokeAdminInvitation(id)
    if (issued.value?.id === id) issued.value = null
  })
}

async function copy() {
  if (!issued.value) return
  try {
    await navigator.clipboard.writeText(issued.value.code)
    copyStatus.value = '已复制'
  } catch {
    copyStatus.value = '请选中邀请码手动复制'
  }
}

onMounted(() => refresh())
const timer = window.setInterval(() => {
  if (document.hidden) return
  if (issued.value || invitations.value.some(i => i.status === 'ACTIVE')) void refresh()
}, 30000)
onUnmounted(() => clearInterval(timer))
</script>

<template>
  <main class="desk invites">
    <div class="page-line">
      <h1>管理员管理</h1>
      <button class="ghost-button" :disabled="busy" @click="refresh()">刷新列表</button>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-else-if="feedback" role="status">{{ feedback }}</p>
    <p v-if="busy && !admins.length">正在加载管理员…</p>
    <article v-for="item in admins" :key="item.id" class="entry account-row">
      <div>
        <strong>{{ item.username }}</strong>
        <small>{{ item.superAdmin ? '超级管理员 · 我' : '普通管理员' }}</small>
      </div>
      <div>
        <strong :class="{ active: item.status === 'ACTIVE' }">
          {{ item.status === 'ACTIVE' ? '已启用' : '已禁用' }}
        </strong>
        <small>注册于 {{ format(item.createdAt) }}</small>
      </div>
      <div v-if="!item.superAdmin" class="controls">
        <button class="ghost-button" :disabled="busy"
          @click="change(item, item.status === 'ACTIVE' ? '禁用' : '启用')">
          {{ item.status === 'ACTIVE' ? '禁用' : '启用' }}
        </button>
        <button class="ghost-button remove" :disabled="busy" @click="change(item, '删除')">删除</button>
      </div>
    </article>

    <div class="page-line">
      <h2>邀请普通管理员</h2>
      <button class="primary-button" :disabled="busy || !!issued" @click="issue">生成邀请码</button>
    </div>
    <p>受邀人可在注册页选择「使用管理员邀请码」创建普通管理员账号，获得举报审核和申诉复核权限。</p>
    <p>每个码 24 小时内有效，仅限一个新账号使用。</p>

    <section v-if="issued" class="issued" aria-live="polite">
      <h2>邀请 {{ issued.id.slice(0, 8) }}</h2>
      <p>邀请码仅在此处显示一次，关闭或离开页面后无法再次查看。</p>
      <div class="actions">
        <code>{{ issued.code }}</code>
        <button class="primary-button" @click="copy">复制邀请码</button>
        <button class="ghost-button" @click="issued = null">关闭</button>
        <span role="status">{{ copyStatus }}</span>
      </div>
      <small>有效期至 {{ format(issued.expiresAt) }}</small>
    </section>

    <div class="page-line">
      <h2>我发出的邀请</h2>
    </div>
    <p v-if="!error && !invitations.length">{{ busy ? '正在加载…' : '还没有发出邀请。' }}</p>
    <article v-for="item in invitations" :key="item.id" class="entry">
      <div>
        <strong>邀请 {{ item.id.slice(0, 8) }}</strong>
        <small>生成于 {{ format(item.createdAt) }}</small>
      </div>
      <div>
        <strong :class="{ active: item.status === 'ACTIVE' }">{{ labels[item.status] }}</strong>
        <small v-if="item.usedAt">{{ item.username }} 于 {{ format(item.usedAt) }} 注册</small>
        <small v-else-if="item.status !== 'REVOKED'">到期时间 {{ format(item.expiresAt) }}</small>
      </div>
      <button
        v-if="item.status === 'ACTIVE'"
        class="ghost-button"
        :disabled="busy"
        @click="revoke(item.id)"
      >撤销</button>
    </article>
  </main>
</template>

<style scoped>
.invites p { margin: 4px 0; line-height: 1.65; color: var(--muted); }
.invites .error { color: #ae322a; }
.issued { margin-top: 20px; padding: 18px; background: var(--wash); border: 1px solid var(--line); }
.invites h2 { margin: 0; }
.actions { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; margin: 15px 0; }
code { user-select: all; overflow-wrap: anywhere; font-size: 18px; }
.entry { display: grid; grid-template-columns: 1fr 1fr 90px; align-items: center; gap: 12px; padding: 18px 0; border-top: 1px solid var(--line); }
.entry small { display: block; margin-top: 6px; overflow-wrap: anywhere; }
.active { color: var(--accent); }
.account-row { grid-template-columns: minmax(0,1fr) 1fr 160px; overflow-wrap: anywhere; }
.controls { display: flex; gap: 10px; justify-content: flex-end; }
.controls .remove { color: #ae322a; }
@media (max-width: 650px) {
  .account-row .controls { grid-area: 1 / 2 / 3 / 3; flex-direction: column; }
  .entry { grid-template-columns: 1fr auto; }
  .entry div { grid-column: 1; }
  .entry button { grid-area: 1 / 2 / 3 / 3; }
}
</style>
