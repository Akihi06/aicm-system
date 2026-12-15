<script setup lang="ts">
import AuditEvents from './AuditEvents.vue'
import { nextTick, computed, onMounted, ref } from 'vue'
import EvidenceSnapshot from './EvidenceSnapshot.vue'
import { useRoute } from 'vue-router'
import { useAccountStore } from '../stores/account'
import * as api from '../api/governance'
import type { Appeal, Report } from '../api/governance'

const auth = useAccountStore()
const path = useRoute().path
const appeals = ref<Appeal[]>([])
const reports = ref<Report[]>([])
const health = ref<Awaited<ReturnType<typeof api.systemStatus>>>()
const active = ref('')
const operation = ref<'priority' | 'review' | 'appeal'>('review')
const decision = ref('')
const reason = ref('')
const malicious = ref(false)
const basis = ref('')
const days = ref(1)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const labels: Record<string, string> = {
  SPACE: '整个空间',
  TASK: '共享事项',
  COMMENT: '评论',
  MEMBER: '空间成员',
  ILLEGAL: '违法违规',
  HARASSMENT: '骚扰攻击',
  FALSE_INFORMATION: '不实信息',
  OTHER: '其他',
  HIDE_CONTENT: '屏蔽内容',
  REMOVE_MEMBER: '移出成员',
  CLOSE_SPACE: '关闭空间',
  NO_ACTION: '不进一步处置',
  RESTRICT_REPORTING: '限制举报',
  NONE: '无特别期望',
}
const history = ref<api.ReviewRecord[]>([])
const kind = ref('')
const search = ref('')
const urgentCount = computed(() => reports.value.filter((r) => r.priority === 'URGENT').length)
const eligibleOnly = ref(false)
const eligibleCount = computed(
  () => appeals.value.filter((a) => a.original_reviewer !== auth.account?.id).length,
)
const available = ref(false)
const priority = ref('')
const match = (...parts: (string | null | undefined)[]) =>
  parts.join(' ').toLowerCase().includes(search.value.trim().toLowerCase())
const filteredReports = computed(() =>
  reports.value.filter(
    (r) =>
      (!priority.value || r.priority === priority.value) &&
      match(
        r.report_id,
        r.space_name,
        labels[r.target_type],
        labels[r.category],
        r.description_text,
        r.evidence_snapshot_json,
      ),
  ),
)
const filteredAppeals = computed(() =>
  appeals.value.filter(
    (a) =>
      (!eligibleOnly.value || a.original_reviewer !== auth.account?.id) &&
      match(a.report_id, a.space_name, a.reason_text, labels[a.action_type], a.result_text, a.evidence_snapshot_json),
  ),
)
const outcomes: Record<string, string> = {
  APPROVED: '通过',
  REJECTED: '驳回',
  UPHELD: '维持',
  ADJUSTED: '调整',
  REVOKED: '撤销',
}
const records = computed(() =>
  history.value.filter(
    (r) =>
      (!kind.value || kind.value === r.kind) &&
      match(
        r.report_id,
        r.reviewer,
        r.review_reason,
        r.recovery_result,
        labels[r.target_type],
        labels[r.category],
        outcomes[r.outcome],
        labels[r.action_type],
      ),
  ),
)
const services = { application: '应用服务', database: '数据库', ai: '智能识别' }
const time = (s: string) => new Date(s).toLocaleString('zh-CN')
function actionFor(type: string) {
  return type === 'SPACE' ? 'CLOSE_SPACE' : type === 'MEMBER' ? 'REMOVE_MEMBER' : 'HIDE_CONTENT'
}
const dialog = ref<HTMLDialogElement>()
const r = computed(() =>
  operation.value !== 'appeal'
    ? reports.value.find((item) => item.report_id === active.value)
    : undefined,
)
const a = computed(() =>
  operation.value === 'appeal'
    ? appeals.value.find((item) => item.appeal_id === active.value)
    : undefined,
)
const recused = computed(() => !!a.value && a.value.original_reviewer === auth.account?.id)
function closeDecision() {
  if (busy.value) return
  dialog.value?.close()
  active.value = error.value = ''
}
async function show(id: string, mode: typeof operation.value, value: string) {
  active.value = id
  operation.value = mode
  decision.value = value
  reason.value = basis.value = error.value = notice.value = ''
  malicious.value = false
  days.value = 1
  await nextTick()
  dialog.value?.showModal()
  if (dialog.value) dialog.value.scrollTop = 0
}
async function load() {
  if (path === '/admin/status') health.value = await api.systemStatus()
  else if (path === '/admin/history') history.value = await api.listHistory()
  else {
    const [pending, reviews] = await Promise.all([api.listPendingReports(), api.listPendingAppeals()])
    reports.value = pending
    appeals.value = reviews
    available.value = true
  }
}
async function run(action: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await action()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '请求失败，请重试'
  } finally {
    busy.value = false
  }
}
function submit() {
  if (recused.value || !reason.value.trim()) return
  return run(async () => {
    const id = active.value
    if (operation.value === 'priority') await api.adjustPriority(id, decision.value, reason.value)
    else if (operation.value === 'appeal') await api.reviewAppeal(id, decision.value, reason.value)
    else {
      const reject = decision.value === 'REJECT'
      const restrict = reject && malicious.value
      await api.reviewReport(id, {
        decision: reject ? 'REJECT' : 'APPROVE',
        action: reject ? 'NO_ACTION' : decision.value,
        reason: reason.value,
        malicious: restrict,
        restrictionDays: restrict ? days.value : undefined,
        maliciousEvidence: restrict ? basis.value : undefined,
      })
    }
    dialog.value?.close()
    active.value = ''
    notice.value = '处理结果已保存'
    try {
      await load()
    } catch {
      error.value = '处理已保存，列表未能更新，请刷新页面。'
    }
  })
}
onMounted(() => run(load))
</script>

<template>
  <main class="desk management-page">
    <div class="page-line">
      <h1>
        {{
          path === '/admin'
            ? '待审核举报'
            : path === '/admin/appeals'
              ? '待复核申诉'
              : path === '/admin/history'
                ? '处理记录'
                : '运行状态'
        }}
      </h1>
      <button class="ghost-button" :disabled="busy" @click="run(load)">刷新</button>
    </div>
    <nav v-if="available" class="review-stats" aria-label="待办统计">
      <RouterLink to="/admin" @click="priority = ''" :class="{ chosen: path === '/admin' && !priority }"
        >待审核举报<strong>{{ reports.length }}</strong></RouterLink
      >
      <button
        v-if="path === '/admin'"
        :aria-pressed="priority === 'URGENT'"
        class="urgency"
        @click="priority = priority === 'URGENT' ? '' : 'URGENT'"
      >
        紧急举报<strong>{{ urgentCount }}</strong>
      </button>
      <RouterLink
        to="/admin/appeals"
        @click="eligibleOnly = false"
        :class="{ chosen: path === '/admin/appeals' && !eligibleOnly }"
        >待复核申诉<strong>{{ appeals.length }}</strong></RouterLink
      >
      <button
        v-if="path === '/admin/appeals'"
        :aria-pressed="eligibleOnly"
        @click="eligibleOnly = !eligibleOnly"
      >
        我可复核<strong>{{ eligibleCount }}</strong>
      </button>
    </nav>
    <p v-if="notice" role="status">
      {{ notice }}　<RouterLink v-if="operation !== 'priority'" to="/admin/history"
        >查看处理记录</RouterLink
      >
    </p>
    <p v-if="busy && !active" role="status">正在加载…</p>
    <p v-if="error && !active" role="alert" class="error">{{ error }}</p>
    <div v-if="path === '/admin/status'">
      <template v-if="health">
        <article v-for="(name, key) in services" :key="key" class="desk-row service-status">
          <strong>{{ name }}</strong>
          <span :class="{ error: health[key].status === 'DOWN' }">{{
            health[key].status === 'UP' ? '可用' : health[key].status === 'CONFIGURED' ? '已配置' : '不可用'
          }}</span>
          <span>{{ health[key].detail }}</span>
        </article>
      </template>
    </div>
    <template v-else-if="path === '/admin/history'">
      <AuditEvents />
      <div class="review-filter">
        <select aria-label="记录类型" v-model="kind">
          <option value="">全部记录</option>
          <option value="REPORT">举报审核</option>
          <option value="APPEAL">申诉复核</option>
        </select>
        <input
          v-model="search"
          aria-label="搜索处理记录"
          type="search"
          placeholder="搜索举报编号、对象、结果、理由或审核人"
        />
        <span>{{ records.length }} 条</span>
      </div>
      <p v-if="!busy && !error && !records.length">
        {{ history.length ? '没有匹配记录，请调整筛选条件。' : '暂无处理记录。' }}
      </p>
      <article class="desk-row" v-for="h in records" :key="h.record_id">
        <header>
          <strong>{{ h.kind === 'REPORT' ? '举报审核' : '申诉复核' }} · {{ outcomes[h.outcome] }}</strong>
          {{ labels[h.target_type] }} · {{ labels[h.category] }}<time>{{ time(h.reviewed_at) }}</time>
        </header>
        <p>{{ h.action_type === 'NONE' ? '未处置' : labels[h.action_type] }}　{{ h.review_reason }}</p>
        <p v-if="h.recovery_result">{{ h.recovery_result }}</p>
        <div class="record-meta"><small>审核人 {{ h.reviewer }}　举报编号</small> <details class="report-ref"><summary :title="h.report_id">{{ h.report_id.slice(0, 8) }}</summary><code>{{ h.report_id }}</code></details></div>
      </article>
    </template>
    <template v-else-if="path === '/admin'">
      <div class="work-tools">
        <strong>举报列表 · {{ filteredReports.length }}</strong
        ><input
          v-model="search"
          type="search"
          aria-label="搜索待审核举报"
          placeholder="搜索编号、空间、类别、说明或原始内容"
        /><select v-model="priority" aria-label="优先级">
          <option value="">所有优先级</option>
          <option value="URGENT">紧急</option>
          <option value="NORMAL">普通</option>
        </select>
      </div>
      <p v-if="reports.length && !filteredReports.length">没有匹配的举报。</p>
      <p v-if="!reports.length && !busy && !error">没有待审核的举报。</p>
      <table class="queue" v-if="filteredReports.length">
        <thead>
          <tr>
            <th>优先级</th>
            <th>空间与对象</th>
            <th>举报说明</th>
            <th>提交时间</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in filteredReports" :key="r.report_id">
            <td :class="{ error: r.priority === 'URGENT' }">
              {{ r.priority === 'URGENT' ? '紧急' : '普通' }}
              <small :title="r.report_id">{{ r.report_id.slice(0, 8) }}</small>
            </td>
            <td>
              {{ r.space_name || '原空间'
              }}<small>{{ labels[r.target_type] }} · {{ labels[r.category] }}</small>
            </td>
            <td>
              <span>{{ r.description_text }}</span
              ><small v-if="(r.same_target_count || 0) > 1"
                >同一对象有 {{ r.same_target_count }} 条待审</small
              >
            </td>
            <td>
              <time>{{ time(r.created_at) }}</time>
            </td>
            <td>
              <button @click="show(r.report_id, 'review', '')">审核</button
              ><button @click="show(r.report_id, 'priority', r.priority)">调整优先级</button>
            </td>
          </tr>
        </tbody>
      </table>
    </template>
    <template v-else>
      <div class="work-tools">
        <strong>申诉列表 · {{ filteredAppeals.length }}</strong
        ><input
          v-model="search"
          type="search"
          aria-label="搜索申诉"
          placeholder="搜索举报编号、空间、申诉理由或原处置"
        />
      </div>
      <p v-if="appeals.length && !filteredAppeals.length">没有匹配的申诉。</p>
      <p v-if="!appeals.length && !busy && !error">没有待复核的申诉。</p>
      <table class="queue" v-if="filteredAppeals.length">
        <thead>
          <tr>
            <th>复核权限</th>
            <th>空间与原处置</th>
            <th>申诉理由</th>
            <th>提交时间</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="a in filteredAppeals" :key="a.appeal_id">
            <td>{{ a.original_reviewer === auth.account?.id ? '需回避' : '可复核' }}<small :title="a.report_id">{{ a.report_id.slice(0, 8) }}</small></td>
            <td>
              {{ a.space_name || '原空间' }}<small>{{ labels[a.action_type] }}</small>
            </td>
            <td>
              <span>{{ a.reason_text }}</span>
            </td>
            <td>
              <time>{{ time(a.created_at) }}</time>
            </td>
            <td>
              <button @click="show(a.appeal_id, 'appeal', '')">
                {{ a.original_reviewer === auth.account?.id ? '查看材料' : '复核' }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>
    </template>
    <dialog
      ref="dialog"
      class="work-drawer review-detail"
      aria-labelledby="decision-title"
      @cancel.prevent="closeDecision"
    >
      <div class="drawer-inner" v-if="active">
        <div class="decision-header">
          <h2 id="decision-title">
            {{
              operation === 'priority'
                ? '调整优先级'
                : operation === 'review'
                  ? '审核举报'
                  : recused
                    ? '申诉材料'
                    : '复核申诉'
            }}
          </h2>
          <button type="button" :disabled="busy" @click="closeDecision">关闭</button>
        </div>
        <article v-if="r" class="desk-row">
          <header>
            {{ r.space_name }}
            <strong>{{ labels[r.target_type] }} · {{ labels[r.category] }}</strong>
            <span class="priority-flag" :class="{ error: r.priority === 'URGENT' }">{{
              r.priority === 'URGENT' ? '紧急' : '普通'
            }}</span>
            <time>{{ time(r.created_at) }}</time>
          </header>
          <p>{{ r.description_text }}</p>
          <small
            >编号 {{ r.report_id.slice(0, 8) }}　同一对象待审 {{ r.same_target_count }} 条　期望处理 ·
            {{ labels[r.expected_action] }}　{{ r.priority_reason }}</small
          >
          <details open>
            <summary>举报材料</summary>
            <EvidenceSnapshot title="举报时的内容" :data="r.evidence_snapshot_json" />
            <EvidenceSnapshot
              v-if="r.current_snapshot_json"
              title="当前内容"
              :data="r.current_snapshot_json"
            />
            <p v-else>当前对象已不可用，请结合原始证据判断。</p>
            <img
              v-if="r.has_attachment"
              loading="lazy"
              :src="'/api/v1/governance/admin/reports/' + r.report_id + '/attachment'"
              alt="举报截图"
            />
          </details>
        </article>
        <article v-if="a" class="desk-row">
          <header>
            {{ a.space_name }} <strong>{{ labels[a.action_type] }}</strong
            ><time>{{ time(a.created_at) }}</time>
          </header>
          <p>申诉理由　{{ a.reason_text }}</p>
          <p>原审核理由　{{ a.original_reason }}</p>
          <details open>
            <summary>原始证据、处置前状态和补充材料</summary>
            <EvidenceSnapshot title="举报时的内容" :data="a.evidence_snapshot_json" />
            <EvidenceSnapshot
              v-if="a.current_snapshot_json"
              title="当前内容"
              :data="a.current_snapshot_json"
            />
            <p v-else>当前对象已不可用，请结合原始证据判断。</p>
            <EvidenceSnapshot title="处置前的状态" :data="a.pre_state_json" />
            <img
              v-if="a.has_report_attachment"
              loading="lazy"
              :src="'/api/v1/governance/admin/reports/' + a.report_id + '/attachment'"
              alt="原举报截图"
            />
            <img
              v-if="a.has_attachment"
              loading="lazy"
              :src="'/api/v1/governance/admin/appeals/' + a.appeal_id + '/attachment'"
              alt="申诉截图"
            />
          </details>
        </article>
        <p v-if="recused">你是原审核人，此案需由其他管理员复核。</p>
        <form v-else @submit.prevent="submit" class="review-form">
          <label
            >处理决定
            <select required v-model="decision">
              <option disabled value="">请选择</option>
              <template v-if="operation === 'priority'"
                ><option value="NORMAL">普通</option>
                <option value="URGENT">紧急</option></template
              >
              <template v-else-if="operation === 'appeal'"
                ><option value="UPHOLD">维持</option>
                <option value="REVOKE">撤销并恢复</option>
                <option
                  v-if="appeals.some((a) => a.appeal_id === active && a.action_type === 'REMOVE_MEMBER')"
                  value="ADJUST"
                >
                  仅解除重新加入限制，需重新邀请
                </option></template
              >
              <template v-else>
                <option value="REJECT">驳回举报</option>
                <option
                  v-for="r in reports.filter((x) => x.report_id === active)"
                  :key="r.report_id"
                  :value="actionFor(r.target_type)"
                >
                  通过并{{ labels[actionFor(r.target_type)] }}
                </option>
                <option value="NO_ACTION">通过，对象已失效</option>
              </template>
            </select>
          </label>
          <small v-if="decision === 'CLOSE_SPACE'"
            >关闭后所有成员将失去访问权限，待处理邀请将失效。</small
          >
          <small v-if="decision === 'REMOVE_MEMBER'">该成员将被移出，且无法通过邀请重新加入。</small>
          <label>理由<textarea v-model.trim="reason" rows="4" maxlength="1000" required /></label>
          <template v-if="decision === 'REJECT'">
            <label><input v-model="malicious" type="checkbox" />有证据表明这是恶意举报</label>
            <template v-if="malicious">
              <label>认定依据<input required v-model.trim="basis" maxlength="1000" /></label>
              <label
                >限制举报天数<input required type="number" v-model.number="days" min="1" max="7"
              /></label>
            </template>
          </template>
          <p v-if="error" role="alert" class="error">{{ error }}</p>
          <footer>
            <button type="button" :disabled="busy" @click="closeDecision">取消</button
            ><button class="primary-button" :disabled="busy || !reason">确认提交</button>
          </footer>
        </form>
      </div>
    </dialog>
  </main>
</template>
<style scoped>
.record-meta { display:flex; align-items:baseline; flex-wrap:wrap; gap:6px; }
.report-ref { font-size:13px; color:var(--accent); }
.report-ref summary { cursor:pointer; font-variant-numeric:tabular-nums; }
.report-ref code { color:var(--muted); user-select:all; overflow-wrap:anywhere; }
</style>
