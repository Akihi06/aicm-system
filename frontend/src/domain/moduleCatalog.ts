export interface AicmModule {
  code: string
  name: string
  responsibility: string
}

export const moduleCatalog: readonly AicmModule[] = [
  { code: 'AICM-1', name: 'Web 客户端', responsibility: '用户端、管理员端与状态呈现' },
  { code: 'AICM-2', name: '账号与会话', responsibility: '身份、凭据、会话与恢复' },
  { code: 'AICM-3', name: '事项管理', responsibility: '私人事项、共享事项与执行状态' },
  { code: 'AICM-4', name: '空间协作', responsibility: '空间、成员、邀请与解散' },
  { code: 'AICM-5', name: 'AI 编排', responsibility: '解析、草稿、确认与模型降级' },
  { code: 'AICM-6', name: '平台治理', responsibility: '举报、证据、处置与申诉' },
  { code: 'AICM-7', name: '通知与审计', responsibility: '系统内通知、日志与追踪号' },
  { code: 'AICM-8', name: '数据与公共基础', responsibility: '持久化、异常、文件与配置' },
] as const

