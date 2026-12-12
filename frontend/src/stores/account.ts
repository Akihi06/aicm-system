import { defineStore } from 'pinia'
import {
  getCurrentAccount,
  login,
  logout,
  registerAccount,
  resetPassword,
  type Account,
  type LoginInput,
  type RegisterAccountInput,
  type RecoveryCodeResult,
} from '../api/account'

export const useAccountStore = defineStore('account', {
  state: () => ({
    account: null as Account | null,
    loading: false,
    error: '',
    recovery: null as RecoveryCodeResult | null,
  }),
  actions: {
    async register(input: RegisterAccountInput) {
      await this.run(async () => {
        const response = await registerAccount(input)
        this.recovery = response.data
        this.account = null
      })
    },
    async resetPassword(input: Parameters<typeof resetPassword>[0]) {
      await this.run(async () => {
        this.recovery = (await resetPassword(input)).data
        this.account = null
      })
    },
    async login(input: LoginInput) {
      await this.run(async () => {
        this.account = (await login(input)).data
      })
    },
    async restore() {
      try {
        this.account = (await getCurrentAccount()).data
      } catch {
        this.account = null
      }
    },
    async logout() {
      await this.run(async () => {
        await logout()
        this.account = null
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
