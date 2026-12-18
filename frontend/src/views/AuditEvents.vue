<script setup lang="ts">
import { ref } from 'vue'
import { listAudit, type AuditEvent } from '../api/governance'

const rows = ref<AuditEvent[]>([])
const trace = ref('')
const busy = ref(false)
const error = ref('')
const labels: Record<string, string> = {
  LOGIN: '登录', LOGOUT: '退出登录', PASSWORD_CHANGED: '修改密码',
  AI_DRAFT_CONFIRMED: '确认 AI 草稿', AI_SUGGESTION_APPLIED: '应用 AI 建议',
  SUPER_ADMIN_ASSIGNED: '指定超级管理员', ADMIN_ENABLED: '启用管理员',
  ADMIN_DISABLED: '禁用管理员', ADMIN_DELETED: '删除管理员',
  ADMIN_INVITE_ISSUED: '生成管理员邀请', ADMIN_INVITE_REVOKED: '撤销管理员邀请',
  ADMIN_INVITE_ACCEPTED: '注册管理员', MEMBER_LEFT: '退出空间', MEMBER_JOINED: '加入空间',
  DEPUTY_GRANTED:'已任命副管理员', DEPUTY_REVOKED:'已取消副管理员',
  TAKEOVER_REQUESTED:'有人申请接管，请在成员与分工中查看', TAKEOVER_CANCELLED:'接管申请已终止',
  TAKEOVER_APPROVED:'接管申请已批准', TAKEOVER_REJECTED:'接管申请已驳回',
  REJOIN_REVIEW:'重新加入的成员有待确认分工',
  TRANSFER_REQUESTED: '发起管理权转让', TRANSFER_REJECTED: '拒绝转让', TRANSFER_CANCELLED: '撤回转让',
  ADMIN_TRANSFERRED: '移交管理权', SPACE_ARCHIVED: '归档空间', SPACE_RESTORED: '恢复空间',
  MEMBER_REMOVED: '移除成员', DISSOLVED: '解散空间', SPACE_UPDATED: '修改空间',
  REPORT_SUBMITTED: '提交举报', REPORT_REVIEWED: '审核举报', REPORT_PRIORITY_CHANGED: '调整优先级',
  APPEAL_SUBMITTED: '提交申诉', APPEAL_REVIEWED: '复核申诉',
  CREATED: '创建', DELETED: '删除', UPDATED: '修改', INVITATION_CANCELLED: '撤销邀请',
}
const targets: Record<string, string> = { PRIVATE_TASK:'私人事项', SHARED_TASK:'共享事项', SPACE:'空间' }
async function search() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try { rows.value = await listAudit(trace.value) }
  catch (e) { error.value = e instanceof Error ? e.message : '查询失败，请重试。' }
  finally { busy.value = false }
}
</script>

<template>
  <details @toggle="($event.target as HTMLDetailsElement).open && search()">
    <summary>操作审计</summary>
    <form @submit.prevent="search">
      <input v-model.trim="trace" aria-label="请求追踪号" maxlength="36" placeholder="输入追踪号，留空查看最近 50 条" />
      <button class="ghost-button" :disabled="busy">查询</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-else-if="busy">正在查询…</p>
    <p v-else-if="!rows.length">未找到记录。</p>
    <ul v-else>
      <li v-for="(row,i) in rows" :key="i">
        <time>{{ new Date(row.created_at).toLocaleString('zh-CN') }}</time>
        <span>{{ row.operation_type === 'SUPER_ADMIN_ASSIGNED' ? '系统初始化' : row.username || '未认证' }} · {{ labels[row.operation_type] || row.operation_type }}
          {{ targets[row.target_type] || '' }} · {{ row.outcome === 'SUCCESS' ? '成功' : '未通过' }}</span>
        <code>{{ row.trace_id || '历史记录无追踪号' }}</code>
      </li>
    </ul>
  </details>
</template>
<style scoped>
details { padding: 14px 0; border-bottom: 1px solid var(--line); }
summary { cursor: pointer; color: var(--accent); }
form, li { display:flex; flex-wrap:wrap; align-items:center; gap:12px; padding:10px 0; }
input { width:min(100%,340px); }
ul { padding:0; max-height:45vh; overflow:auto; }
li { border-top:1px solid var(--line); font-size:14px; }
code { margin-left:auto; overflow-wrap:anywhere; color:var(--muted); }
</style>
