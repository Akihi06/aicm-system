<script setup lang="ts">
import RecoveryEmail from './RecoveryEmail.vue'
import { validateEmailCode } from '../domain/emailCode'
import { sendRegistrationCode, sendResetCode } from '../api/account'
import { computed, onUnmounted, onMounted, reactive, ref } from 'vue'
import { useAccountStore } from '../stores/account'
import { initializeCsrf, refreshCsrf, emailEnabled } from '../api/csrf'

import { useRoute, useRouter } from 'vue-router'
const router = useRouter()
const route = useRoute()
const account = useAccountStore()
const mode = ref<'login' | 'register' | 'reset' | 'change'>(account.account ? 'change' : 'login')
const csrfReady = ref(false)
const loginForm = reactive({ username: '', password: '' })
const adminRegistration = ref(false)
const adminInviteCode = ref('')
function setAdminRegistration(enabled: boolean) {
  adminRegistration.value = enabled
  adminInviteCode.value = ''
  account.error = ''
}
const registerForm = reactive({ username: '', password: '', passwordConfirmation: '' })
const registerEmail = ref('')
const registerCode = ref('')
const skipEmail = ref(false)
const bindNow = computed(() => emailEnabled.value && !skipEmail.value)
const registerWait = ref(0)
const usernameInput = ref<HTMLInputElement>()
const emailInput = ref<HTMLInputElement>()

function clearRegistrationCode() {
  registerCode.value = codeStatus.value = account.error = ''
}
function toggleRegistrationEmail() {
  skipEmail.value = !skipEmail.value
  clearRegistrationCode()
}
async function requestRegistrationCode() {
  if (codeBusy.value || registerWait.value || !usernameInput.value?.reportValidity() ||
      !emailInput.value?.reportValidity()) return
  clearRegistrationCode()
  codeBusy.value = true
  try {
    await sendRegistrationCode(registerForm.username, registerEmail.value)
    registerWait.value = 60
    codeStatus.value = '已发送绑定邮件，验证码 5 分钟内有效。'
  } catch (e) {
    account.error = e instanceof Error ? e.message : '发送失败，请稍后重试'
  } finally {
    codeBusy.value = false
  }
}
const resetForm = reactive({
  username: '',
  recoveryCode: '',
  newPassword: '',
  newPasswordConfirmation: '',
})
const changeForm = reactive({ oldPassword: '', newPassword: '', newPasswordConfirmation: '' })
const passwordVisibility = reactive<Record<string, boolean>>({})

const demoMailbox = import.meta.env.VITE_DEMO_MAILBOX
const recoveryMethod = ref<'email' | 'offline'>(emailEnabled.value ? 'email' : 'offline')
const emailCode = ref('')
const codeStatus = ref('')
const codeBusy = ref(false)
const remaining = ref(0)
const timer = window.setInterval(() => {
  if (remaining.value) remaining.value--
  if (registerWait.value) registerWait.value--
}, 1000)
onUnmounted(() => clearInterval(timer))
function selectMethod(method: 'email' | 'offline') {
  recoveryMethod.value = method
  account.error = codeStatus.value = emailCode.value = resetForm.recoveryCode = ''
}
async function requestCode() {
  if (codeBusy.value || remaining.value) return
  account.error = codeStatus.value = ''
  codeBusy.value = true
  try {
    await sendResetCode(resetForm.username)
    remaining.value = 60
    codeStatus.value = '如果该账号已绑定邮箱，请查收邮件。验证码 5 分钟内有效。'
  } catch (e) {
    account.error = e instanceof Error ? e.message : '发送失败，请稍后重试'
  } finally {
    codeBusy.value = false
  }
}
function togglePasswordVisibility(field: string) {
  passwordVisibility[field] = !passwordVisibility[field]
}

function switchMode(nextMode: 'login' | 'register' | 'reset') {
  if (mode.value === nextMode || codeBusy.value || account.loading) return
  skipEmail.value = false
  registerEmail.value = registerCode.value = ''
  for (const key of Object.keys(passwordVisibility)) passwordVisibility[key] = false
  if (nextMode === 'reset') resetForm.username = loginForm.username
  loginForm.password = registerForm.password = registerForm.passwordConfirmation = ''
  resetForm.recoveryCode =
    resetForm.newPassword =
    resetForm.newPasswordConfirmation =
    emailCode.value =
    codeStatus.value =
      ''
  mode.value = nextMode
  setAdminRegistration(false)
}

onMounted(async () => {
  try {
    if (account.account) await initializeCsrf()
    else await refreshCsrf()
    recoveryMethod.value = emailEnabled.value ? 'email' : 'offline'
    csrfReady.value = true
  } catch {
    account.error = '安全令牌初始化失败，请刷新页面后重试'
    return
  }
})

async function submitLogin() {
  if (account.account || account.loading || !csrfReady.value) return
  try {
    await account.login(loginForm)
    loginForm.password = ''
    const next = route.query.next
    const destination = typeof next === 'string' && /^\/(tasks|collaboration|notifications|ai|governance|admin(?:\/[a-z]+)?)(?:[?#]|$)/.test(next)
      ? next : (account.admin ? '/admin' : '/tasks')
    await router.replace(destination)
  } catch {
    // Store exposes the server-safe error message beside the form.
  }
}

async function submitReset() {
  try {
    if (resetForm.newPassword !== resetForm.newPasswordConfirmation) {
      account.error = '两次输入的密码不一致'
      return
    }
    if (recoveryMethod.value === 'email') {
      const { username, newPassword, newPasswordConfirmation } = resetForm
      await account.resetByEmail({
        username,
        code: emailCode.value,
        newPassword,
        newPasswordConfirmation,
      })
    } else await account.resetPassword(resetForm)
    loginForm.username = resetForm.username
  } catch {
    // Store exposes the safe error message beside the form.
  }
}

async function submitRegistration() {
  if (codeBusy.value || account.loading || !csrfReady.value) return
  try {
    if (adminRegistration.value && !adminInviteCode.value) {
      account.error = '请输入管理员邀请码'
      return
    }
    await account.register({
      ...registerForm,
      ...(bindNow.value ? { email: registerEmail.value, emailCode: registerCode.value } : {}),
      adminInviteCode: adminRegistration.value ? adminInviteCode.value : undefined,
    })
    registerCode.value = registerEmail.value = codeStatus.value = ''
    adminInviteCode.value = registerForm.password = registerForm.passwordConfirmation = ''
    loginForm.username = registerForm.username
  } catch {
    // Store exposes the server-safe error message beside the form.
  }
}

async function submitChange() {
  try {
    await account.changePassword(changeForm)
  } catch {
    // Store exposes the server-safe error message beside the form.
  }
}
function finishRecovery() {
  switchMode('login')
  account.recovery = null
}
</script>

<template>
  <main v-if="account.account && mode === 'login'" class="desk" role="status">
    <h2>登录成功，正在跳转…</h2>
  </main>
  <main v-else :class="account.account ? 'desk profile' : 'auth-shell'">
    <aside v-if="!account.account" class="login-picture">
      <div class="wordmark">
        <svg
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
        >AICM
      </div>
      <a
        class="credit"
        href="https://xcb.scu.edu.cn/xczy/xyfj.htm"
        target="_blank"
        rel="noopener noreferrer"
        >摄影来源 · 四川大学宣传部</a
      >
    </aside>
    <section class="auth-card" aria-labelledby="auth-title">
      <button
        v-if="!account.recovery && !account.account && mode === 'reset'"
        class="auth-back-action"
        type="button"
        :disabled="codeBusy || account.loading"
        @click="switchMode('login')"
      >
        ← 返回登录
      </button>
      <p v-if="!account.account && mode !== 'reset' && !account.recovery" class="eyebrow">
        协同事项管理系统
      </p>
      <h1 id="auth-title">
        {{
          account.recovery
            ? '保存恢复码'
            : mode === 'login'
              ? '登录'
              : mode === 'register'
                ? '创建账号'
                : mode === 'reset'
                  ? '找回密码'
                  : '账号设置'
        }}
      </h1>

      <section v-if="account.recovery" class="status-card" aria-live="polite">
        <strong>{{ mode === 'register' ? (adminRegistration ? '普通管理员账号已创建' : '账号已创建') : '密码已更新' }}，请保存恢复码</strong>
        <code>{{ account.recovery.recoveryCode }}</code>
        <p>{{ account.recovery.recoveryCodeNotice }}</p>
        <p v-if="mode === 'register'">
          {{ bindNow ? '邮箱已绑定，忘记密码时可使用邮箱验证码。'
            : emailEnabled ? '登录后可在账号设置中绑定邮箱，方便找回密码。' : '此站点暂不提供邮件找回。' }}
        </p>
        <button type="button" @click="finishRecovery">我已保存，返回登录</button>
      </section>

      <div
        v-else-if="mode === 'login' || mode === 'register'"
        class="auth-tabs"
        role="tablist"
        aria-label="账号操作"
      >
        <button
          type="button"
          :disabled="account.loading || codeBusy"
          role="tab"
          :aria-selected="mode === 'login'"
          :class="{ active: mode === 'login' }"
          @click="switchMode('login')"
        >
          登录
        </button>
        <button
          type="button"
          :disabled="account.loading || codeBusy"
          role="tab"
          :aria-selected="mode === 'register'"
          :class="{ active: mode === 'register' }"
          @click="switchMode('register')"
        >
          注册
        </button>
      </div>

      <div v-else-if="account.account && mode === 'change'" class="account-name">
        <strong>{{ account.account.username }}</strong
        >　{{ account.superAdmin ? '超级管理员' : account.admin ? '普通管理员' : '普通用户' }}
      </div>

      <form v-if="!account.recovery && mode === 'login'" @submit.prevent="submitLogin">
        <label
          >账号<input v-model.trim="loginForm.username" required maxlength="32" autocomplete="username"
        /></label>
        <div class="auth-field">
          <label for="login-password">密码</label>
          <div class="password-input">
            <input
              id="login-password"
              v-model="loginForm.password"
              required
              maxlength="64"
              :type="passwordVisibility.login ? 'text' : 'password'"
              autocomplete="current-password"
            />
            <button
              type="button"
              :aria-label="passwordVisibility.login ? '隐藏密码' : '显示密码'"
              :aria-pressed="passwordVisibility.login"
              @click="togglePasswordVisibility('login')"
            >
              {{ passwordVisibility.login ? '隐藏' : '显示' }}
            </button>
          </div>
        </div>
        <div class="auth-form-tools">
          <button
            class="auth-text-action"
            type="button"
            :disabled="account.loading"
            @click="switchMode('reset')"
          >
            忘记密码？
          </button>
        </div>
        <button class="primary-button" :disabled="account.loading || !csrfReady" type="submit">
          {{ account.loading ? '登录中…' : '登录' }}
        </button>
      </form>

      <form
        v-else-if="!account.recovery && !account.account && mode === 'register'"
        class="registration-form"
        @submit.prevent="submitRegistration"
      >
        <small>账号为 4 至 32 位字母、数字或下划线。密码为 15 至 64 个字符。</small>
        <label
          >账号<input
            ref="usernameInput"
            v-model.trim="registerForm.username"
            :disabled="codeBusy || account.loading"
            @input="clearRegistrationCode"
            required
            minlength="4"
            maxlength="32"
            pattern="[A-Za-z0-9_]+"
            autocomplete="username"
        /></label>
        <div v-if="emailEnabled && csrfReady" class="auth-field">
          <div class="email-row">
            <label v-if="bindNow" for="register-email">邮箱</label>
            <span v-else>暂不绑定邮箱</span>
            <button type="button" class="auth-text-action" :disabled="codeBusy || account.loading"
                    @click="toggleRegistrationEmail">
              {{ bindNow ? '稍后绑定邮箱' : '现在绑定' }}
            </button>
          </div>
          <template v-if="bindNow">
            <input id="register-email" ref="emailInput" v-model.trim="registerEmail"
                   type="email" required maxlength="254" autocomplete="email"
                   :placeholder="demoMailbox ? 'student@aicm.test' : '推荐绑定，用于找回密码'"
                   :disabled="codeBusy || account.loading" @input="clearRegistrationCode" />
            <label for="register-code">邮箱验证码</label>
            <div class="email-row">
              <input id="register-code" v-model.trim="registerCode" required maxlength="6"
                     @invalid="validateEmailCode" @input="validateEmailCode"
                     pattern="[0-9]{6}" autocomplete="one-time-code" inputmode="numeric"
                     placeholder="6 位数字" :disabled="codeBusy || account.loading" />
              <button type="button" class="ghost-button"
                      :disabled="codeBusy || account.loading || !!registerWait"
                      @click="requestRegistrationCode">
                {{ codeBusy ? '发送中…' : registerWait ? registerWait + ' 秒后重发' : '发送验证码' }}
              </button>
            </div>
            <small v-if="codeStatus" role="status">{{ codeStatus }}</small>
            <small v-if="demoMailbox">仅支持 @aicm.test 测试地址。<a :href="demoMailbox" target="_blank" rel="noopener">查看模拟收件箱</a></small>
          </template>
          <small v-else>请保存注册后的恢复码。登录后可在账号设置中绑定邮箱。</small>
        </div>
        <div class="auth-field">
          <label for="register-password">密码</label>
          <div class="password-input">
            <input
              id="register-password"
              v-model="registerForm.password"
              required
              minlength="15"
              maxlength="64"
              :type="passwordVisibility.register ? 'text' : 'password'"
              autocomplete="new-password"
            />
            <button
              type="button"
              :aria-label="passwordVisibility.register ? '隐藏密码' : '显示密码'"
              :aria-pressed="passwordVisibility.register"
              @click="togglePasswordVisibility('register')"
            >
              {{ passwordVisibility.register ? '隐藏' : '显示' }}
            </button>
          </div>
        </div>
        <div class="auth-field">
          <label for="register-password-confirmation">确认密码</label>
          <div class="password-input">
            <input
              id="register-password-confirmation"
              v-model="registerForm.passwordConfirmation"
              required
              minlength="15"
              maxlength="64"
              :type="passwordVisibility.registerConfirmation ? 'text' : 'password'"
              autocomplete="new-password"
            />
            <button
              type="button"
              :aria-label="passwordVisibility.registerConfirmation ? '隐藏确认密码' : '显示确认密码'"
              :aria-pressed="passwordVisibility.registerConfirmation"
              @click="togglePasswordVisibility('registerConfirmation')"
            >
              {{ passwordVisibility.registerConfirmation ? '隐藏' : '显示' }}
            </button>
          </div>
        </div>
        <div class="auth-form-tools">
          <button
            type="button"
            class="auth-text-action"
            :disabled="account.loading"
            :aria-expanded="adminRegistration"
            @click="setAdminRegistration(!adminRegistration)"
          >
            {{ adminRegistration ? '改为普通注册' : '使用管理员邀请码' }}
          </button>
        </div>
        <template v-if="adminRegistration">
          <label>管理员邀请码
            <input
              v-model.trim="adminInviteCode"
              required
              maxlength="64"
              autocomplete="off"
              autocapitalize="off"
              :spellcheck="false"
              :disabled="account.loading"
              placeholder="粘贴超级管理员发来的邀请码"
            />
          </label>
          <small>此账号用于审核举报和申诉，不能管理个人事项。邀请码仅可使用一次。</small>
        </template>
        <button class="primary-button" :disabled="account.loading || codeBusy || !csrfReady" type="submit">
          {{ account.loading ? '创建中…' : adminRegistration ? '注册为普通管理员' : '创建账号' }}
        </button>
      </form>

      <form
        v-else-if="!account.recovery && !account.account && mode === 'reset'"
        @submit.prevent="submitReset"
      >
        <div v-if="emailEnabled" class="reset-methods">
          <button
            type="button"
            :aria-pressed="recoveryMethod === 'email'"
            :disabled="codeBusy || account.loading"
            @click="selectMethod('email')"
          >
            邮箱验证码
          </button>
          <button
            type="button"
            :aria-pressed="recoveryMethod === 'offline'"
            :disabled="codeBusy || account.loading"
            @click="selectMethod('offline')"
          >
            恢复码
          </button>
        </div>
        <small>{{
          recoveryMethod === 'email'
            ? '验证码只发往该账号已绑定的邮箱。未绑定可改用恢复码。'
            : '请输入注册或上次修改密码时保存的最新恢复码。'
        }}</small>
        <label
          >账号<input
            v-model.trim="resetForm.username"
            required
            minlength="4"
            maxlength="32"
            autocomplete="username"
            :disabled="codeBusy"
            @input="codeStatus = emailCode = ''"
        /></label>
        <template v-if="recoveryMethod === 'email'">
          <div class="auth-field">
            <label for="email-code">邮箱验证码</label>
            <div class="email-row">
              <input
                id="email-code"
                v-model.trim="emailCode"
                @invalid="validateEmailCode"
                @input="validateEmailCode"
                required
                maxlength="6"
                pattern="[0-9]{6}"
                inputmode="numeric"
                autocomplete="one-time-code"
                placeholder="6 位数字"
              />
              <button
                class="ghost-button"
                type="button"
                :disabled="
                  !csrfReady ||
                  codeBusy ||
                  account.loading ||
                  !!remaining ||
                  resetForm.username.length < 4
                "
                @click="requestCode"
              >
                {{ codeBusy ? '发送中…' : remaining ? remaining + ' 秒后重发' : '发送验证码' }}
              </button>
            </div>
          </div>
          <small v-if="codeStatus" role="status"
            >{{ codeStatus }}
            <a v-if="demoMailbox" :href="demoMailbox" target="_blank" rel="noopener noreferrer"
              >打开本机测试收件箱</a
            ></small
          >
        </template>
        <label v-else
          >恢复码<input v-model.trim="resetForm.recoveryCode" required autocomplete="off"
        /></label>
        <small>新密码需要 15 至 64 个字符。重置成功后需重新登录。</small>
        <div class="auth-field">
          <label for="reset-password">新密码</label>
          <div class="password-input">
            <input
              id="reset-password"
              v-model="resetForm.newPassword"
              required
              minlength="15"
              maxlength="64"
              :type="passwordVisibility.reset ? 'text' : 'password'"
              autocomplete="new-password"
            />
            <button
              type="button"
              :aria-label="passwordVisibility.reset ? '隐藏新密码' : '显示新密码'"
              :aria-pressed="passwordVisibility.reset"
              @click="togglePasswordVisibility('reset')"
            >
              {{ passwordVisibility.reset ? '隐藏' : '显示' }}
            </button>
          </div>
        </div>
        <div class="auth-field">
          <label for="reset-password-confirmation">确认新密码</label>
          <div class="password-input">
            <input
              id="reset-password-confirmation"
              v-model="resetForm.newPasswordConfirmation"
              required
              minlength="15"
              maxlength="64"
              :type="passwordVisibility.resetConfirmation ? 'text' : 'password'"
              autocomplete="new-password"
            />
            <button
              type="button"
              :aria-label="passwordVisibility.resetConfirmation ? '隐藏确认新密码' : '显示确认新密码'"
              :aria-pressed="passwordVisibility.resetConfirmation"
              @click="togglePasswordVisibility('resetConfirmation')"
            >
              {{ passwordVisibility.resetConfirmation ? '隐藏' : '显示' }}
            </button>
          </div>
        </div>
        <button
          class="primary-button"
          :disabled="account.loading || codeBusy || !csrfReady"
          type="submit"
        >
          {{ account.loading ? '重置中…' : '重置密码' }}
        </button>
      </form>

      <template v-else-if="!account.recovery && account.account && mode === 'change'">
        <div class="profile-options">
          <RecoveryEmail v-if="csrfReady" />
          <details class="change-settings" :open="!!account.error">
            <summary>修改密码</summary>
            <form @submit.prevent="submitChange">
              <small>新密码为 15 至 64 个字符。修改后旧会话和旧恢复码将失效。</small>
              <div class="auth-field">
                <label for="change-old-password">原密码</label>
                <div class="password-input">
                  <input
                    id="change-old-password"
                    v-model="changeForm.oldPassword"
                    required
                    maxlength="64"
                    :type="passwordVisibility.changeOld ? 'text' : 'password'"
                    autocomplete="current-password"
                  />
                  <button
                    type="button"
                    :aria-label="passwordVisibility.changeOld ? '隐藏原密码' : '显示原密码'"
                    :aria-pressed="passwordVisibility.changeOld"
                    @click="togglePasswordVisibility('changeOld')"
                  >
                    {{ passwordVisibility.changeOld ? '隐藏' : '显示' }}
                  </button>
                </div>
              </div>
              <div class="auth-field">
                <label for="change-new-password">新密码</label>
                <div class="password-input">
                  <input
                    id="change-new-password"
                    v-model="changeForm.newPassword"
                    required
                    minlength="15"
                    maxlength="64"
                    :type="passwordVisibility.changeNew ? 'text' : 'password'"
                    autocomplete="new-password"
                  />
                  <button
                    type="button"
                    :aria-label="passwordVisibility.changeNew ? '隐藏新密码' : '显示新密码'"
                    :aria-pressed="passwordVisibility.changeNew"
                    @click="togglePasswordVisibility('changeNew')"
                  >
                    {{ passwordVisibility.changeNew ? '隐藏' : '显示' }}
                  </button>
                </div>
              </div>
              <div class="auth-field">
                <label for="change-new-password-confirmation">确认新密码</label>
                <div class="password-input">
                  <input
                    id="change-new-password-confirmation"
                    v-model="changeForm.newPasswordConfirmation"
                    required
                    minlength="15"
                    maxlength="64"
                    :type="passwordVisibility.changeConfirmation ? 'text' : 'password'"
                    autocomplete="new-password"
                  />
                  <button
                    type="button"
                    :aria-label="
                      passwordVisibility.changeConfirmation ? '隐藏确认新密码' : '显示确认新密码'
                    "
                    :aria-pressed="passwordVisibility.changeConfirmation"
                    @click="togglePasswordVisibility('changeConfirmation')"
                  >
                    {{ passwordVisibility.changeConfirmation ? '隐藏' : '显示' }}
                  </button>
                </div>
              </div>
              <button class="primary-button" :disabled="account.loading || !csrfReady" type="submit">
                {{ account.loading ? '修改中…' : '修改密码' }}
              </button>
            </form>
          </details>
        </div></template
      >
      <p v-if="account.error" class="error" role="alert">{{ account.error }}</p>
    </section>
  </main>
</template>
