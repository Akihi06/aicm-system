<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAccountStore } from '../stores/account'

const account = useAccountStore()
const router = useRouter()
const mode = ref<'login' | 'register' | 'reset'>('login')
const loginForm = reactive({ username: '', password: '' })
const registerForm = reactive({ username: '', password: '', passwordConfirmation: '' })
const resetForm = reactive({ username: '', recoveryCode: '', newPassword: '', newPasswordConfirmation: '' })

async function submitLogin() {
  try {
    await account.login(loginForm)
    // Registration deliberately does not log the user in; the recovery code must be saved first.
  } catch {
    // Store exposes the server-safe error message beside the form.
  }
}

async function submitReset() {
  try {
    await account.resetPassword(resetForm)
  } catch {
    // Store exposes the safe error message beside the form.
  }
}

async function submitRegistration() {
  try {
    await account.register(registerForm)
    await router.push('/')
  } catch {
    // Store exposes the server-safe error message beside the form.
  }
}
</script>

<template>
  <main class="auth-shell">
    <section class="auth-card" aria-labelledby="auth-title">
      <RouterLink class="back-link" to="/">← 返回首页</RouterLink>
      <p class="eyebrow">AICM · 账号与会话</p>
      <h1 id="auth-title">{{ mode === 'login' ? '登录' : mode === 'register' ? '创建账号' : '重置密码' }}</h1>

      <section v-if="account.recovery" class="status-card" aria-live="polite">
        <strong>请立即保存新的恢复码</strong>
        <code>{{ account.recovery.recoveryCode }}</code>
        <p>{{ account.recovery.recoveryCodeNotice }}</p>
        <button type="button" @click="mode = 'login'; account.recovery = null">我已保存，返回登录</button>
      </section>

      <div v-else class="auth-tabs" role="tablist" aria-label="账号操作">
        <button type="button" :class="{ active: mode === 'login' }" @click="mode = 'login'">登录</button>
        <button type="button" :class="{ active: mode === 'register' }" @click="mode = 'register'">注册</button>
        <button type="button" :class="{ active: mode === 'reset' }" @click="mode = 'reset'">忘记密码</button>
      </div>

      <form v-if="!account.recovery && mode === 'login'" @submit.prevent="submitLogin">
        <label>账号<input v-model.trim="loginForm.username" required maxlength="32" autocomplete="username" /></label>
        <label>密码<input v-model="loginForm.password" required maxlength="64" type="password" autocomplete="current-password" /></label>
        <button class="primary-button" :disabled="account.loading" type="submit">
          {{ account.loading ? '登录中…' : '登录' }}
        </button>
      </form>

      <form v-else-if="!account.recovery && mode === 'register'" @submit.prevent="submitRegistration">
        <label>账号<input v-model.trim="registerForm.username" required minlength="4" maxlength="32" pattern="[A-Za-z0-9_]+" autocomplete="username" /></label>
        <label>密码<input v-model="registerForm.password" required minlength="15" maxlength="64" type="password" autocomplete="new-password" /></label>
        <label>确认密码<input v-model="registerForm.passwordConfirmation" required minlength="15" maxlength="64" type="password" autocomplete="new-password" /></label>
        <button class="primary-button" :disabled="account.loading" type="submit">
          {{ account.loading ? '创建中…' : '创建账号' }}
        </button>
      </form>

      <form v-else-if="!account.recovery" @submit.prevent="submitReset">
        <label>账号<input v-model.trim="resetForm.username" required maxlength="32" autocomplete="username" /></label>
        <label>恢复码<input v-model.trim="resetForm.recoveryCode" required autocomplete="off" /></label>
        <label>新密码<input v-model="resetForm.newPassword" required minlength="15" maxlength="64" type="password" autocomplete="new-password" /></label>
        <label>确认新密码<input v-model="resetForm.newPasswordConfirmation" required minlength="15" maxlength="64" type="password" autocomplete="new-password" /></label>
        <button class="primary-button" :disabled="account.loading" type="submit">{{ account.loading ? '重置中…' : '重置密码' }}</button>
      </form>

      <p v-if="account.error" class="error" role="alert">{{ account.error }}</p>
    </section>
  </main>
</template>
