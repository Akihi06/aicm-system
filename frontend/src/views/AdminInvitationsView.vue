<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import * as api from '../api/governance'
import { confirmAction } from './confirmAction'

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
    invitations.value = await api.listAdminInvitations()
    if (!invitations.value.some(i => i.id === issued.value?.id && i.status === 'ACTIVE')) {
      issued.value = null
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '操作失败，请刷新记录。'
  } finally {
    busy.value = false
  }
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
      <h1>管理员邀请</h1>
      <button class="primary-button" :disabled="busy || !!issued" @click="issue">生成邀请码</button>
    </div>
    <p>请只邀请可信任的人。对方在注册页选择「使用管理员邀请码」，即可创建系统管理员账号。</p>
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
      <button class="ghost-button" :disabled="busy" @click="refresh()">刷新记录</button>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-else-if="!invitations.length">{{ busy ? '正在加载…' : '还没有发出邀请。' }}</p>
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
@media (max-width: 650px) {
  .entry { grid-template-columns: 1fr auto; }
  .entry div { grid-column: 1; }
  .entry button { grid-area: 1 / 2 / 3 / 3; }
}
</style>
