<script setup lang="ts">
import { onMounted } from 'vue'
import { useAccountStore } from '../stores/account'

const account = useAccountStore()
onMounted(() => account.restore())
</script>

<template>
  <main class="home-shell">
    <nav class="home-nav" aria-label="主导航">
      <RouterLink class="brand" to="/">AICM</RouterLink>
      <div class="home-nav-actions">
        <template v-if="account.account">
          <RouterLink class="nav-link" to="/tasks">我的事项</RouterLink>
          <RouterLink class="nav-link" to="/collaboration">共享协作</RouterLink>
          <RouterLink class="nav-link" to="/ai">AI 助手</RouterLink>
          <RouterLink class="nav-link" to="/governance">举报与申诉</RouterLink>
          <span class="account-name">{{ account.account.username }}</span>
          <button class="text-button" type="button" :disabled="account.loading" @click="account.logout">退出登录</button>
        </template>
        <RouterLink v-else class="nav-link" to="/account">登录 / 注册</RouterLink>
      </div>
    </nav>

    <section class="product-hero" aria-labelledby="home-title">
      <div class="product-copy">
        <p class="product-kicker">AI 协同事项管理</p>
        <h1 id="home-title">把事情说清楚，<br>和团队一起推进。</h1>
        <p class="product-summary">在一个共享空间里安排事项、明确分工、同步进度，让每个人都知道接下来该做什么。</p>
        <div class="product-actions">
          <RouterLink v-if="account.account" class="primary-link" to="/tasks">查看我的事项</RouterLink>
          <RouterLink v-else class="primary-link" to="/account">开始使用</RouterLink>
          <span v-if="account.account" class="welcome-text">欢迎回来，{{ account.account.username }}</span>
          <span v-else class="privacy-note">账号数据仅用于本系统协作</span>
        </div>
      </div>

      <div class="workflow-card" aria-label="协作流程示意">
        <div class="workflow-row"><span class="workflow-number">1</span><div><strong>建立共享空间</strong><p>邀请成员，集中协作信息。</p></div></div>
        <div class="workflow-row"><span class="workflow-number">2</span><div><strong>分配事项</strong><p>明确负责人、要求和截止时间。</p></div></div>
        <div class="workflow-row"><span class="workflow-number">3</span><div><strong>同步进度</strong><p>更新状态、评论并保留变更记录。</p></div></div>
      </div>
    </section>

    <section class="product-features" aria-label="主要功能">
      <article><span>空间</span><h2>围绕团队组织工作</h2><p>成员、邀请、事项和通知统一归入共享空间。</p></article>
      <article><span>分工</span><h2>责任与状态一目了然</h2><p>支持单人或多人执行，并由执行者持续更新进度。</p></article>
      <article><span>记录</span><h2>重要变化有迹可循</h2><p>保留评论和关键变更记录，减少协作中的信息丢失。</p></article>
    </section>
  </main>
</template>
