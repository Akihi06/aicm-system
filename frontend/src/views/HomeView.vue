<script setup lang="ts">
import { onMounted } from 'vue'
import { moduleCatalog } from '../domain/moduleCatalog'
import { useAccountStore } from '../stores/account'
import { useSystemStore } from '../stores/system'

const system = useSystemStore()
const account = useAccountStore()
onMounted(() => {
  system.refresh()
  account.restore()
})
</script>

<template>
  <main class="shell">
    <header class="hero">
      <p class="eyebrow">AICM · 设计基线 V1.4</p>
      <h1>AI协同事项管理系统</h1>
      <p class="summary">框架已按八个设计模块建立。业务能力将从接口契约和领域规则开始逐步实现。</p>
      <div class="hero-actions">
        <button type="button" :disabled="system.loading" @click="system.refresh">
          {{ system.loading ? '检查中…' : '检查服务状态' }}
        </button>
        <button v-if="account.account" type="button" :disabled="account.loading" @click="account.logout">
          退出 {{ account.account.username }}
        </button>
        <RouterLink v-if="account.account" class="button-link" to="/collaboration">进入共享协作</RouterLink>
        <RouterLink v-else class="button-link" to="/account">登录 / 注册</RouterLink>
      </div>
    </header>

    <section aria-labelledby="status-title">
      <h2 id="status-title">服务状态</h2>
      <p v-if="system.error" class="error">{{ system.error }}</p>
      <div v-else class="status-grid">
        <article v-for="key in ['application', 'database', 'ai'] as const" :key="key" class="status-card">
          <span>{{ { application: '应用', database: '数据库', ai: 'AI 服务' }[key] }}</span>
          <strong :class="system.status?.[key].status === 'UP' ? 'up' : 'down'">
            {{ system.status?.[key].status ?? '等待检查' }}
          </strong>
        </article>
      </div>
      <p v-if="system.traceId" class="trace">追踪号：{{ system.traceId }}</p>
    </section>

    <section aria-labelledby="module-title">
      <h2 id="module-title">设计模块</h2>
      <div class="module-grid">
        <article v-for="module in moduleCatalog" :key="module.code" class="module-card">
          <span>{{ module.code }}</span>
          <h3>{{ module.name }}</h3>
          <p>{{ module.responsibility }}</p>
        </article>
      </div>
    </section>
  </main>
</template>

