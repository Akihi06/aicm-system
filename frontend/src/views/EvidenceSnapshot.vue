<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ data?: string; title: string }>()
const fields: Record<string,string> = {
  title:'事项标题', requirement_text:'事项要求', due_at:'截止时间', overall_status:'完成情况',
  content:'评论内容', created_at:'发表时间', moderation_status:'显示状态', name:'空间名称',
  description:'空间说明', status:'空间状态', role:'成员角色', joined_at:'加入时间',
  ended_at:'离开时间', user_id:'用户编号', activeMembers:'在册成员数'
}
const states: Record<string,string> = {
  NOT_STARTED:'未开始', IN_PROGRESS:'进行中', COMPLETED:'已完成', VISIBLE:'可见',
  HIDDEN:'已屏蔽', ACTIVE:'正常', CLOSED:'已关闭', DISSOLVED:'已解散',
  ADMIN:'空间管理员', SPACE_ADMIN:'空间管理员', MEMBER:'成员'
}
function display(key:string, value:unknown) {
  if (value == null || value === '') return key === 'ended_at' ? '尚未离开' : '未填写'
  if (Array.isArray(value)) return String(value.length)
  if (key.endsWith('_at')) {
    const date = new Date(String(value))
    if (!Number.isNaN(date.getTime())) return date.toLocaleString('zh-CN')
  }
  const text = String(value)
  return ['overall_status','moderation_status','status','role'].includes(key) ? states[text] ?? text : text
}
const rows = computed(() => {
  try {
    const data = JSON.parse(props.data || '{}')
    return Object.entries(fields)
      .filter(([key]) => Object.prototype.hasOwnProperty.call(data,key))
      .map(([key,label]) => ({key, label, value:display(key,data[key])}))
  } catch {
    return []
  }
})
</script>

<template>
  <div class="evidence">
    <strong>{{ title }}</strong>
    <dl v-if="rows.length">
      <template v-for="row in rows" :key="row.key">
        <dt>{{ row.label }}</dt>
        <dd>{{ row.value }}</dd>
      </template>
    </dl>
    <details v-if="data" :open="!rows.length">
      <summary>原始记录</summary>
      <pre>{{ data }}</pre>
    </details>
    <p v-else>暂无记录</p>
  </div>
</template>

<style scoped>
.evidence { background:#f6f8fa; margin:10px 0; padding:14px 18px; }
dl { display:grid; grid-template-columns:6em minmax(0,1fr); gap:6px; }
dt { color:#535f70; }
dd { margin:0; white-space:pre-wrap; }
.evidence details { margin:0; font-size:13px; }
</style>
