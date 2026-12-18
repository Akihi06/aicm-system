<script setup lang="ts">
import { useCollaborationStore } from './stores/collaboration'
import { unreadNotificationCount } from './api/collaboration'
import { computed, ref, watch, onUnmounted, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAccountStore } from './stores/account'
import { emailStatus } from './api/account'

const auth = useAccountStore()
const router = useRouter()
const route = useRoute()
const suggestEmail = ref(false)
watch(() => auth.account?.id, async id => {
  suggestEmail.value = false
  if (!id) return
  try {
    const { data } = await emailStatus()
    if (auth.account?.id === id) suggestEmail.value = data.enabled && !data.maskedEmail
  } catch {
    // A missing reminder must never block login.
  }
})
watch(() => route.path, path => {
  if (path === '/account') suggestEmail.value = false
})
const links = computed(() =>
  auth.admin
    ? [
        ['/admin', '举报审核'],
        ['/admin/appeals', '申诉复核'],
        ['/admin/takeovers', '空间接管'],
        ['/admin/history', '处理记录'],
        ...(auth.superAdmin ? [['/admin/accounts', '管理员管理']] : []),
        ['/admin/status', '运行状态'],
      ]
    : [
        ['/tasks', '我的事项'],
        ['/collaboration', '共享空间'],
        ['/ai', '智能录入'],
        ['/notifications', '消息中心'],
        ['/governance', '举报与申诉'],
      ],
)
const icons: Record<string, string> = {
  '/tasks': 'M5 4h14v17H5zM9 2v4m6-4v4M8 13l3 3 5-6',
  '/collaboration': 'M3 7h18v13H3zM8 7V4h8v3M3 12h18m-11 0v2h4v-2',
  '/ai': 'M12 4H4v16h16v-8M9 15l1-4 9-9 3 3-9 9z',
  '/notifications': 'M3 5h18v14H3zM3 6l9 7 9-7',
  '/governance': 'M12 2 4 5v6q0 7 8 11 8-4 8-11V5ZM12 8v4m0 4v.1',
  '/admin': 'M5 21V3m0 1c4-4 10 4 15 0v10c-5 4-11-4-15 0',
  '/admin/appeals': 'M9 5h11v14H9m0-12-5 5 5 5m-5-5h12',
  '/admin/takeovers': 'M3 7h18v14H3zM7 7V3h10v4M8 13l3 3 5-6',
  '/admin/history': 'M3 5v5h5M3 10a9 9 0 1 1 1 7m8-10v5l3 2',
  '/admin/accounts': 'M13 21H3v-2a5 5 0 0 1 5-5h2a5 5 0 0 1 4 2M13 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0M19 8v7m-3.5-3.5h7',
  '/admin/status': 'M2 12h5l3-8 4 16 3-8h5',
}
const collaboration = useCollaborationStore()
const today = ref(new Date())
const collapsed = ref(false)
try {
  collapsed.value = localStorage.getItem('aicm-collapse-campus') === '1'
} catch {}
function togglePhoto() {
  collapsed.value = !collapsed.value
  try {
    localStorage.setItem('aicm-collapse-campus', collapsed.value ? '1' : '0')
  } catch {}
}
const home = computed(() => route.path === '/tasks' && !auth.admin)
let requestId = 0
let refreshing = false
async function refreshBadge() {
  today.value = new Date()
  if (!auth.account || auth.admin || document.hidden || refreshing) return
  const id = ++requestId
  refreshing = true
  try {
    const unreadCount = await unreadNotificationCount()
    if (id === requestId) collaboration.unreadCount = unreadCount
  } catch {
    /* Keep the last successful count until the next refresh. */
  } finally {
    refreshing = false
  }
}
watch(
  () => auth.account?.id,
  () => {
    requestId++
    void refreshBadge()
  },
  { immediate: true },
)
let timer: number
function sessionEnded() {
  if (!auth.account || auth.loading) return
  auth.setSession(null)
  auth.recovery = null
  auth.error = '登录已失效，请重新登录。'
  if (route.path === '/account') {
    window.location.reload()
    return
  }
  void router.replace('/account')
}
onMounted(() => {
  window.addEventListener('aicm-session-ended', sessionEnded)
  window.addEventListener('focus', refreshBadge)
  document.addEventListener('visibilitychange', refreshBadge)
  timer = window.setInterval(refreshBadge, 1500)
})
onUnmounted(() => {
  window.removeEventListener('aicm-session-ended', sessionEnded)
  window.removeEventListener('focus', refreshBadge)
  clearInterval(timer)
})
const sessionVersion = ref(0)
async function logout() {
  if (auth.loading) return
  // Let leave guards run before ending a session with unsaved changes.
  if (route.path !== '/account' && (await router.replace('/account'))) return
  try {
    await auth.logout()
  } catch {
    /* AccountView displays the store error. */
  } finally {
    if (!auth.account) sessionVersion.value++
  }
}
</script>
<template>
  <div :class="{ 'admin-theme': auth.admin, 'signed-in': auth.account }">
    <header v-if="auth.account" class="mast" :class="{ scenic: home && !collapsed }">
      <div class="mast-inner">
        <RouterLink class="wordmark" :to="auth.admin ? '/admin' : '/tasks'"
          ><svg
            width="34"
            height="34"
            viewBox="0 0 36 36"
            fill="none"
            stroke="currentColor"
            stroke-width="1.65"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
          >
            <path d="M7 5h22v26H7zM12 3v5m12-5v5M7 12h22M12 21l4 4 9-9" /></svg
          >AICM<span v-if="auth.admin">平台管理</span></RouterLink
        >
        <nav :aria-label="auth.admin ? '管理导航' : '主导航'">
          <RouterLink v-for="[path, label] in links" :key="path" :to="path" :aria-label="label">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path :d="icons[path]" /></svg>
            {{ label
            }}<span v-if="path === '/notifications' && collaboration.unreadCount" class="nav-count">{{
              collaboration.unreadCount
            }}</span>
          </RouterLink>
        </nav>
        <div class="mast-user">
          <button v-if="home && collapsed" type="button" class="photo-show" aria-expanded="false" @click="togglePhoto">展开校景</button>
          <RouterLink to="/account" title="账号设置">{{ auth.account.username }}</RouterLink
          ><button type="button" @click="logout">退出</button>
        </div>
      </div>
      <div v-if="home && !collapsed" class="campus-date">
        <p>
          <b>{{ today.getMonth() + 1 }}</b
          >月<b>{{ today.getDate() }}</b
          >日 <span>{{ today.toLocaleDateString('zh-CN', { weekday: 'long' }) }}</span>
        </p>
        <div class="photo-tools">
        <a
          class="credit"
          href="https://xcb.scu.edu.cn/xczy/xyfj.htm"
          target="_blank"
          rel="noopener noreferrer"
          >摄影来源 · 四川大学宣传部</a
        >
        <button type="button" aria-expanded="true" @click="togglePhoto">收起校景</button>
        </div>
      </div>
    </header>
    <aside v-if="auth.account && suggestEmail && route.path !== '/account'" class="email-reminder">
      <span>绑定邮箱后，忘记密码也能用验证码找回。</span>
      <RouterLink to="/account">去绑定</RouterLink>
      <button type="button" class="auth-text-action" @click="suggestEmail = false">稍后再说</button>
    </aside>
    <RouterView :key="(route.path === '/collaboration' ? route.path : route.fullPath) + ':' + sessionVersion" />
  </div>
</template>
