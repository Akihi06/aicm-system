import { defineStore } from 'pinia'
import {
  changePassword,
  getCurrentAccount,
  login,
  logout,
  registerAccount,
  resetPassword,
  resetByEmail,
  type Account,
  type LoginInput,
  type RegisterAccountInput,
  type RecoveryCodeResult,
} from '../api/account'
import { getRole } from '../api/governance'
import { useCollaborationStore } from './collaboration'
import { usePrivateTasksStore } from './privateTasks'
import { initializeCsrf, refreshCsrf } from '../api/csrf'

export const useAccountStore = defineStore('account', {
  state: () => ({
    admin: false,
    account: null as Account | null,
    loading: false,
    error: '',
    recovery: null as RecoveryCodeResult | null,
  }),
  actions: {
    setSession(account: Account | null, admin = false) {
      if (this.account?.id !== account?.id || this.admin !== admin) {
        useCollaborationStore().$reset()
        usePrivateTasksStore().$reset()
      }
      this.account = account
      this.admin = admin
    },
    async register(input: RegisterAccountInput) {
      await this.run(async () => {
        const response = await registerAccount(input)
        this.recovery = response.data
        this.setSession(null)
      })
    },
    async resetByEmail(input: Parameters<typeof resetByEmail>[0]) {
      await this.run(async () => {
        this.recovery = (await resetByEmail(input)).data
        this.setSession(null)
      })
    },
    async resetPassword(input: Parameters<typeof resetPassword>[0]) {
      await this.run(async () => {
        this.recovery = (await resetPassword(input)).data
        this.setSession(null)
      })
    },
    async changePassword(input: Parameters<typeof changePassword>[0]) {
      await this.run(async () => {
        this.recovery = (await changePassword(input)).data
        this.setSession(null)
        await refreshCsrf()
      })
    },
    async login(input: LoginInput) {
      await this.run(async () => {
        const user = (await login(input)).data
        await refreshCsrf()
        this.setSession(user, (await getRole()).systemAdmin)
      })
    },
    async restore() {
      try {
        const user = (await getCurrentAccount()).data
        this.setSession(user, (await getRole()).systemAdmin)
      } catch {
        this.setSession(null)
      }
    },
    async logout() {
      await this.run(async () => {
        await initializeCsrf()
        await logout()
        this.setSession(null)
        await refreshCsrf()
      })
    },
    async run(action: () => Promise<void>) {
      this.loading = true
      this.error = ''
      this.recovery = null
      try {
        await action()
      } catch (error) {
        this.error = error instanceof Error ? error.message : '账号请求失败'
        throw error
      } finally {
        this.loading = false
      }
    },
  },
})
