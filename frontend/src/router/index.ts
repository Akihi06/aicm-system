import { createRouter, createWebHistory } from 'vue-router'
import { useAccountStore } from '../stores/account'
import { initializeCsrf } from '../api/csrf'
import AdminInvitationsView from '../views/AdminInvitationsView.vue'
import TakeoverReview from '../views/TakeoverReview.vue'
import AdminView from '../views/AdminView.vue'
import NotificationsView from '../views/NotificationsView.vue'
import AccountView from '../views/AccountView.vue'
import CollaborationView from '../views/CollaborationView.vue'
import MyTasksView from '../views/MyTasksView.vue'
import AiAssistantView from '../views/AiAssistantView.vue'
import GovernanceView from '../views/GovernanceView.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/tasks' },
    { path: '/notifications', component: NotificationsView },
    { path: '/admin', component: AdminView, meta: { admin: true } },
    { path: '/admin/appeals', component: AdminView, meta: { admin: true } },
    { path: '/admin/takeovers', component: TakeoverReview, meta: { admin: true } },
    { path: '/admin/history', component: AdminView, meta: { admin: true } },
    { path: '/admin/accounts', component: AdminInvitationsView, meta: { admin: true, superAdmin: true } },
    { path: '/admin/invitations', redirect: '/admin/accounts' },
    { path: '/admin/status', component: AdminView, meta: { admin: true } },
    {
      path: '/account',
      name: 'account',
      component: AccountView,
    },
    { path: '/collaboration', name: 'collaboration', component: CollaborationView },
    { path: '/tasks', name: 'tasks', component: MyTasksView },
    { path: '/ai', name: 'ai', component: AiAssistantView },
    { path: '/governance', name: 'governance', component: GovernanceView },
  ],
})

router.beforeEach(async to => {
  const auth = useAccountStore()
  await auth.restore()
  if (to.path === '/account') return true
  if (!auth.account) return { path: '/account', query: { next: to.fullPath } }
  if (to.meta.admin && !auth.admin) return '/tasks'
  if (to.meta.superAdmin && !auth.superAdmin) return '/admin'
  if (!to.meta.admin && auth.admin) return '/admin'
  await initializeCsrf().catch(() => undefined)
  return true
})

export default router

