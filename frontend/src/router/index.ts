import { createRouter, createWebHistory } from 'vue-router'
import HomeView from '../views/HomeView.vue'
import AccountView from '../views/AccountView.vue'
import CollaborationView from '../views/CollaborationView.vue'
import MyTasksView from '../views/MyTasksView.vue'
import AiAssistantView from '../views/AiAssistantView.vue'
import GovernanceView from '../views/GovernanceView.vue'

export default createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      name: 'home',
      component: HomeView,
    },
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

