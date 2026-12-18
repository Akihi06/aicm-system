<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { confirmAction } from './confirmAction'
import { onUnmounted } from 'vue'
import { useRoute, onBeforeRouteLeave } from 'vue-router'
import { useAccountStore } from '../stores/account'
import * as spaceApi from '../api/collaboration'
import * as gov from '../api/governance'

const route = useRoute()
const auth = useAccountStore()
const actionsTab = ref(route.query.tab === 'actions')
const reports = ref<gov.Report[]>([]),
  actions = ref<gov.Action[]>([])
const spaces = ref<spaceApi.Space[]>([]),
  previous = ref<Awaited<ReturnType<typeof gov.recentSpaces>>>([])
const options = ref<{ id: string; label: string }[]>([])
const form = reactive({
  spaceId: '',
  targetType: 'SPACE',
  targetId: '',
  description: '',
  category: 'OTHER',
  expectedAction: 'NONE',
})
const past = computed(() => previous.value.some((s) => s.space_id === form.spaceId))
const attachment = ref<File | null>(null),
  appealFile = ref<File | null>(null)
const active = ref(''),
  reason = ref(''),
  message = ref(''),
  error = ref(''),
  busy = ref(false)
const selfSpace = computed(() => form.targetType === 'SPACE' && !!auth.account &&
  spaces.value.some(s => s.id === form.spaceId && s.adminId === auth.account?.id))
const dirty = () => !!(form.description || attachment.value || reason.value || appealFile.value)
onBeforeRouteLeave(() => !auth.account || !dirty() || confirmAction('放弃尚未提交的内容？','离开后，举报或申诉的文字和附件将丢失。','放弃并离开'))
function warn(event: BeforeUnloadEvent) {
  if (dirty()) { event.preventDefault(); event.returnValue = true }
}
onMounted(() => window.addEventListener('beforeunload', warn))
onUnmounted(() => window.removeEventListener('beforeunload', warn))
const names: Record<string, string> = {
  ILLEGAL: '违法违规',
  HARASSMENT: '骚扰攻击',
  FALSE_INFORMATION: '不实信息',
  OTHER: '其他',
  SPACE: '空间',
  TASK: '共享事项',
  MEMBER: '成员',
  COMMENT: '评论',
  PENDING: '待处理',
  REJECTED: '已驳回',
  APPROVED: '已通过',
  ACTIVE: '已生效',
  REVOKED: '已撤销',
  UPHELD: '已维持',
  ADJUSTED: '已调整',
  HIDE_CONTENT: '屏蔽内容',
  REMOVE_MEMBER: '移出成员',
  CLOSE_SPACE: '关闭空间',
  RESTRICT_REPORTING: '限制举报',
  NO_ACTION: '不进一步处置',
  NONE: '未处置',
}
const file = (e: Event) => (e.target as HTMLInputElement).files?.[0] || null
async function run(fn: () => Promise<void>) {
  busy.value = true
  error.value = message.value = ''
  try {
    await fn()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '请求失败'
  } finally {
    busy.value = false
  }
}
async function reload() {
  reports.value = await gov.listMyReports()
  actions.value = await gov.listMyActions()
}
async function targets() {
  const { spaceId, targetType } = form
  form.expectedAction = 'NONE'
  form.targetId = ''
  options.value = []
  if (!spaceId) return
  if (targetType === 'SPACE') {
    form.targetId = spaceId
    return
  }
  if (past.value) {
    const historical = await gov.recentTargets(spaceId)
    if (form.spaceId === spaceId && form.targetType === targetType)
      options.value = historical.filter((x) => x.kind === targetType)
    return
  }
  let next: { id: string; label: string }[]
  if (targetType === 'MEMBER') {
    const { members } = await spaceApi.getSpace(spaceId)
    next = members
      .filter((m) => m.userId !== auth.account?.id)
      .map((m) => ({ id: m.userId, label: m.username }))
  } else {
    const tasks = await spaceApi.listTasks(spaceId)
    if (targetType === 'TASK')
      next = tasks
        .filter((t) => t.task.creatorId !== auth.account?.id)
        .map((t) => ({ id: t.task.id, label: t.task.title }))
    else
      next = (
        await Promise.all(
          tasks.map(async (t) =>
            (await spaceApi.listComments(t.task.id))
              .filter((c) => c.authorId !== auth.account?.id)
              .map((c) => ({
                id: c.id,
                label: t.task.title + ' · ' + c.authorUsername + ' · ' + c.content.slice(0, 50),
              })),
          ),
        )
      ).flat()
  }
  if (form.spaceId === spaceId && form.targetType === targetType) options.value = next
}
onMounted(() =>
  run(async () => {
    spaces.value = await spaceApi.listSpaces()
    previous.value = await gov.recentSpaces()
    await reload()
    if (route.query.record) {
      await nextTick()
      const target = document.querySelector<HTMLElement>('.desk-row.highlight-record')
      if (target) target.scrollIntoView({ block: 'center' })
      else message.value = '这条记录已不可用，请查看最新处理结果。'
    }
    if (spaces.value.some((s) => s.id === route.query.space)) {
      form.spaceId = String(route.query.space)
      await targets()
    }
  }),
)
function report(e: Event) {
  const element = e.target as HTMLFormElement
  return run(async () => {
    await gov.submitReport(form, attachment.value)
    form.description = ''
    attachment.value = null
    const input = element.querySelector('input[type=file]') as HTMLInputElement
    input.value = ''
    message.value = '举报已受理，可在“我的举报”查看进度。'
    try {
      await reload()
    } catch {
      error.value = '提交成功，记录未能刷新。请重新打开页面，无需再次提交。'
    }
  })
}
function appeal() {
  return run(async () => {
    await gov.submitAppeal(active.value, reason.value, appealFile.value)
    active.value = ''
    reason.value = ''
    appealFile.value = null
    message.value = '申诉已提交，由另一位管理员复核。复核期间原处置仍然有效。'
    try {
      await reload()
    } catch {
      error.value = '提交成功，记录未能刷新。请重新打开页面，无需再次提交。'
    }
  })
}
async function startAppeal(id: string) {
  if ((reason.value || appealFile.value) && !await confirmAction('放弃未提交的申诉？','已填写的理由和附件将清空。','放弃申诉')) return
  active.value = id
  reason.value = ''
  appealFile.value = null
}
</script>

<template>
  <main class="desk">
    <div class="page-line">
      <h1>举报与申诉</h1>
      <div class="switcher">
        <button :aria-pressed="!actionsTab" @click="actionsTab = false">我的举报</button
        ><button :aria-pressed="actionsTab" @click="actionsTab = true">处置与申诉</button>
      </div>
    </div>
    <p v-if="busy" role="status">处理中…</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="message" role="status">{{ message }}</p>
    <div v-if="!actionsTab" class="report-grid">
      <article class="governance-form">
        <h2>提交举报</h2>
        <form @submit.prevent="report">
          <fieldset :disabled="busy" style="border:0;padding:0;margin:0;min-width:0;display:grid;gap:12px">
          <label
            >相关空间<select required v-model="form.spaceId" @change="run(targets)">
              <option value="">请选择空间</option>
              <option v-for="s in spaces" :key="s.id" :value="s.id">{{ s.name }}</option>
              <option v-for="s in previous" :key="s.space_id" :value="s.space_id">
                {{ s.name }}（已离开）
              </option>
            </select></label
          >
          <label
            >举报对象<select v-model="form.targetType" @change="run(targets)">
              <option value="SPACE">整个空间</option>
              <option value="MEMBER">成员</option>
              <option value="TASK">共享事项</option>
              <option value="COMMENT">评论</option>
            </select></label
          >
          <template v-if="form.targetType !== 'SPACE'">
            <small v-if="past"
              >仅列出离开前可核对的相关对象。若找不到，可选择整个空间并在说明中注明详情。</small
            >
            <label
              >具体对象<select required v-model="form.targetId">
                <option value="">请选择</option>
                <option v-for="o in options" :value="o.id" :key="o.id">{{ o.label }}</option>
              </select></label
            >
          </template>
          <label
            >类别<select v-model="form.category">
              <option value="ILLEGAL">违法违规</option>
              <option value="HARASSMENT">骚扰攻击</option>
              <option value="FALSE_INFORMATION">不实信息</option>
              <option value="OTHER">其他</option>
            </select></label
          >
          <label
            >期望处理<select v-model="form.expectedAction">
              <option value="NONE">无特别期望</option>
              <option v-if="['TASK', 'COMMENT'].includes(form.targetType)" value="HIDE_CONTENT">
                屏蔽内容
              </option>
              <option v-if="form.targetType === 'MEMBER'" value="REMOVE_MEMBER">移出成员</option>
              <option value="CLOSE_SPACE">关闭空间</option>
            </select></label
          >
          <label
            >说明（10 至 1000 字）<textarea
              required
              minlength="10"
              maxlength="1000"
              v-model.trim="form.description"
            />
          </label>
          <label
            >补充截图（可选）<input
              type="file"
              accept="image/png,image/jpeg"
              @change="attachment = file($event)"
          /></label>
          <small>期望处理仅供审核参考。系统根据类别、影响范围和同一对象的待审数量计算紧急等级。</small>
          <p v-if="selfSpace" role="alert">不能举报本人管理的整个空间，请选择其他成员、事项或评论。</p>
          <button class="primary-button" :disabled="busy || !form.targetId || selfSpace">提交举报</button>
          </fieldset>
        </form>
      </article>
      <div>
        <h2>我的举报</h2>
        <p v-if="!busy && !error && !reports.length">暂无举报记录</p>
        <article
          v-for="r in reports"
          :key="r.report_id"
          class="desk-row"
          :class="{ 'highlight-record': route.query.record === r.report_id }"
        >
          <header>
            <strong>{{ r.space_name || '原空间' }} · {{ names[r.target_type] }}</strong
            >{{ names[r.report_status] }}<time>{{ new Date(r.created_at).toLocaleString('zh-CN') }}</time>
          </header>
          <p>{{ r.description_text }}</p>
          <p>期望处理 · {{ r.expected_action === 'NONE' ? '无特别期望' : names[r.expected_action] || '未记录' }}</p>
          <small>{{ names[r.category] }}　举报编号 {{ r.report_id.slice(0, 8) }}</small>
          <p v-if="r.reviewed_at">处理时间　{{ new Date(r.reviewed_at).toLocaleString('zh-CN') }}</p>
          <p v-if="r.actual_action || r.review_reason">
            {{ r.actual_action && names[r.actual_action] }}　{{ r.review_reason }}
          </p>
        </article>
      </div>
    </div>
    <template v-else>
      <p v-if="!busy && !error && !actions.length">暂无针对你的平台处置。</p>
      <article
        class="desk-row"
        v-for="a in actions"
        :key="a.action_id"
        :class="{
          'highlight-record':
            route.query.record &&
            (route.query.record === a.action_id || route.query.record === a.appeal_id),
        }"
      >
        <header>
          <strong>{{ names[a.action_type] }}</strong
          >{{ names[a.action_status] }}<time>{{ new Date(a.created_at).toLocaleString() }}</time>
        </header>
        <p>
          {{ a.space_name || '原空间' }} · {{ names[a.target_type] }}　举报编号
          {{ a.report_id.slice(0, 8) }}
        </p>
        <p>原处置　{{ a.result_text }}</p>
        <small v-if="!a.appeal_status || a.appeal_status === 'PENDING'">申诉不会自动暂停原处置。</small>
        <p v-if="a.appeal_reason">复核理由　{{ a.appeal_reason }}</p>
        <p v-if="a.appeal_status">
          {{
            a.appeal_status === 'PENDING'
              ? '申诉待复核'
              : '复核结果　' + names[a.appeal_status] + '原处置'
          }}　{{ a.recovery_result }}
        </p>
        <small v-else-if="Date.now() - Date.parse(a.created_at) > 7 * 86400000">已超过七天申诉期</small>
        <form v-else-if="active === a.action_id" @submit.prevent="appeal" class="appeal-form">
          <label
            >申诉理由<textarea v-model.trim="reason" minlength="10" maxlength="1000" required />
          </label>
          <label
            >补充截图（可选）<input
              type="file"
              accept="image/png,image/jpeg"
              @change="appealFile = file($event)"
          /></label>
          <div>
            <button type="button" @click="startAppeal('')">取消</button
            ><button class="primary-button" :disabled="busy">提交申诉</button>
          </div>
        </form>
        <button v-else class="ghost-button" @click="startAppeal(a.action_id)">提出申诉</button
        ><small v-if="!a.appeal_status && Date.now() - Date.parse(a.created_at) <= 7 * 86400000"
          >可在 {{ new Date(Date.parse(a.created_at) + 7 * 86400000).toLocaleString() }} 前申诉一次</small
        >
      </article>
    </template>
  </main>
</template>
