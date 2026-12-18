<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { validateEmailCode } from '../domain/emailCode'
import { bindEmail, emailStatus, sendBindingCode, type EmailStatus } from '../api/account'

const demoMailbox = import.meta.env.VITE_DEMO_MAILBOX
const showPassword = ref(false)
const status = ref<EmailStatus>()
const email = ref('')
const password = ref('')
const code = ref('')
const sentTo = ref('')
const busy = ref(false)
const message = ref('')
const error = ref('')
const wait = ref(0)
const editing = ref(false)
const timer = window.setInterval(() => {
  if (wait.value) wait.value--
}, 1000)
onUnmounted(() => clearInterval(timer))
async function run(fn: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  message.value = error.value = ''
  try {
    await fn()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '请求失败，请重试'
  } finally {
    busy.value = false
  }
}
function refresh() {
  return run(async () => {
    status.value = (await emailStatus()).data
  })
}
onMounted(refresh)
function send() {
  return run(async () => {
    await sendBindingCode(email.value, password.value)
    showPassword.value = false
    sentTo.value = email.value
    password.value = code.value = ''
    wait.value = 60
    message.value = '验证码已发送至 ' + sentTo.value + '，5 分钟内有效。'
  })
}
function cancel() {
  password.value = code.value = sentTo.value = email.value = message.value = error.value = ''
  showPassword.value = false
  editing.value = false
}
function confirm() {
  return run(async () => {
    status.value = (await bindEmail(sentTo.value, code.value)).data
    cancel()
    message.value = '邮箱已验证，忘记密码时可用它接收验证码。'
  })
}
function editEmail() {
  editing.value = true
  message.value = ''
}
</script>

<template>
  <section class="email-settings">
    <div class="email-row">
      <strong>找回密码的邮箱</strong>
      <button
        v-if="status?.enabled && !editing"
        class="auth-text-action"
        @click="editEmail"
      >
        {{ status.maskedEmail ? '更换邮箱' : '绑定邮箱' }}
      </button>
    </div>
    <p v-if="status">
      {{ status.maskedEmail ? '已绑定 ' + status.maskedEmail : status.enabled ? '建议绑定邮箱，忘记密码时可通过验证码找回。' : '尚未绑定邮箱'
      }}{{ status.enabled ? '' : '。邮件服务未配置，目前可用恢复码找回密码。' }}
    </p>
    <p v-if="status?.demo && editing">
      本机演示仅支持 @aicm.test 测试邮箱。请使用虚拟账号，勿输入真实邮箱。
    </p>
    <form v-if="editing && !sentTo" @submit.prevent="send">
      <label
        >{{ status?.maskedEmail ? '新邮箱地址' : '邮箱地址' }}<input
          v-model.trim="email"
          type="email"
          maxlength="254"
          autocomplete="email"
          :placeholder="status?.demo ? 'student@aicm.test' : status?.maskedEmail ? '请输入与当前绑定邮箱不同的地址' : '请输入常用邮箱'"
          required
          :disabled="busy"
      /></label>
      <div class="auth-field">
        <label for="binding-password">当前密码</label>
        <div class="password-input">
          <input
            id="binding-password"
            v-model="password"
            :type="showPassword ? 'text' : 'password'"
            maxlength="64"
            required
            autocomplete="current-password"
            :disabled="busy"
          />
          <button
            type="button"
            :aria-pressed="showPassword"
            :aria-label="showPassword ? '隐藏当前密码' : '显示当前密码'"
            @click="showPassword = !showPassword"
          >
            {{ showPassword ? '隐藏' : '显示' }}
          </button>
        </div>
      </div>
      <div class="email-row">
        <button type="button" class="ghost-button" :disabled="busy" @click="cancel">取消</button>
        <button class="primary-button" :disabled="busy || wait > 0">
          {{ busy ? '发送中…' : wait ? wait + ' 秒后可重发' : '发送验证码' }}
        </button>
      </div>
    </form>
    <form v-else-if="editing" @submit.prevent="confirm">
      <label
        >邮箱验证码<input
          v-model.trim="code"
          @invalid="validateEmailCode"
          @input="validateEmailCode"
          required
          inputmode="numeric"
          autocomplete="one-time-code"
          pattern="[0-9]{6}"
          maxlength="6"
          placeholder="6 位数字"
      /></label>
      <div class="email-row">
        <button
          type="button"
          class="ghost-button"
          :disabled="busy"
          @click="sentTo = code = message = error = ''"
        >
          返回重发
        </button>
        <button class="primary-button" :disabled="busy || code.length !== 6">确认绑定</button>
      </div>
    </form>
    <p v-if="error" role="alert" class="error">
      {{ error }} <button v-if="!status" @click="refresh">重试</button>
    </p>
    <p v-if="message" role="status">
      {{ message }}
      <a
        v-if="sentTo && status?.demo && demoMailbox"
        :href="demoMailbox"
        target="_blank"
        rel="noopener noreferrer"
        >打开本机测试收件箱</a
      >
    </p>
  </section>
</template>
