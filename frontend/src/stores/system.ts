import { defineStore } from 'pinia'
import { getSystemStatus, type SystemStatus } from '../api/system'

export const useSystemStore = defineStore('system', {
  state: () => ({
    status: null as SystemStatus | null,
    traceId: '',
    loading: false,
    error: '',
  }),
  actions: {
    async refresh() {
      this.loading = true
      this.error = ''
      try {
        const response = await getSystemStatus()
        this.status = response.data
        this.traceId = response.traceId
      } catch (error) {
        this.error = error instanceof Error ? error.message : '系统状态查询失败'
      } finally {
        this.loading = false
      }
    },
  },
})

