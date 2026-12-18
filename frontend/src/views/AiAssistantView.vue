<script setup lang="ts">
import { createOnce } from '../api/createOnce'
const confirmOnce = createOnce()
const confirming = ref(false)
import { onBeforeRouteLeave } from 'vue-router'
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useAccountStore } from '../stores/account'
import { confirmAction } from './confirmAction'
import { listMyTasks } from '../api/privateTasks'
import { listSpaces, listTasks, getSpace, type Space, type SpaceDetails } from '../api/collaboration'
import { imageProblem, pastedScreenshot } from '../domain/noticeImage'
import * as ai from '../api/ai'
import type { AiDraft, AiSuggestion } from '../api/ai'
const cloud = import.meta.env.VITE_AICM_CLOUD === 'true'
const route = useRoute()
const account = useAccountStore()
const spaces = ref<Space[]>([])
const chosenSpace = ref<SpaceDetails | null>(null)
const suggestions = ref<AiSuggestion[]>([])
const destinationLink = ref('')
const elapsed = ref(0)
const analyzing = ref(false)
let interval: number
const mode = ref<'CREATE' | 'UPDATE'>('CREATE'),
  inputMode = ref<'TEXT' | 'IMAGE'>('TEXT'),
  raw = ref(''),
  sourceDate = ref(''),
  image = ref<File | null>(null),
  imagePreview = ref('')
const drafts = ref<AiDraft[]>([]),
  selected = ref<string[]>([]),
  destination = ref<'PRIVATE' | 'SHARED'>('PRIVATE'),
  spaceId = ref('')
const fresh = ref<string[]>([])
let lastInput = ''
const picks = reactive<
  Record<string, { mode: 'SINGLE' | 'MULTI'; extra: string[]; mapping: Record<string, string> }>
>({})
const chosenDrafts = computed(() => pendingDrafts.value.filter((d) => selected.value.includes(d.id)))
const targetKey = ref(''),
  suggestion = ref<AiSuggestion | null>(null),
  message = ref(''),
  error = ref(''),
  loading = ref(false)
const expired = ref(false)
const pendingDrafts = computed(() => drafts.value
  .filter((d) => d.status === 'PENDING')
  .sort((a, b) => Number(fresh.value.includes(b.id)) - Number(fresh.value.includes(a.id))))
const rawInput = ref<HTMLTextAreaElement>()
const comparing = computed(() => mode.value === 'CREATE' &&
  pendingDrafts.value.some(d => fresh.value.includes(d.id)))
type Target = {
  key: string
  label: string
  task: { title: string; version?: number; lastEditVersion?: number; requirement?: string; dueAt?: string; spaceId?: string }
}
const targetOptions = ref<Target[]>([])
const targetSearch = ref('')
const targetGroups = computed(() => {
  const needle = targetSearch.value.trim().toLowerCase()
  const buckets = new Map<string, Target[]>()
  for (const t of targetOptions.value) {
    if (!t.label.toLowerCase().includes(needle)) continue
    const key = t.task.spaceId || ''
    if (!buckets.has(key)) buckets.set(key, [])
    buckets.get(key)!.push(t)
  }
  return [...buckets].map(([key, items]) => ({
    key,
    label: spaces.value.find((s) => s.id === key)?.name || '私人事项',
    items,
  }))
})
const remainingChecks = computed(() =>
  chosenDrafts.value.reduce((n, d) => n + d.uncertainFields.length, 0),
)
const selectedTarget = computed(() => targetOptions.value.find((t) => t.key === targetKey.value)?.task)
const stale = computed(() => {
  const current = selectedTarget.value
  const change = suggestion.value
  if (!change) return false
  if (current?.version == null || change.baseVersion > current.version) return true
  return change.baseVersion < (current.lastEditVersion ?? current.version)
})
const pendingChanges = computed(() =>
  suggestions.value.flatMap((change) => {
    const target = targetOptions.value.find(
      (t) => t.key === change.targetTaskType + ':' + change.targetTaskId,
    )
    return target && change.status === 'PENDING' ? [{ change, target }] : []
  }),
)
const visibleChanges = computed(() =>
  pendingChanges.value.filter(({ target }) =>
    targetKey.value
      ? target.key === targetKey.value
      : target.label.toLowerCase().includes(targetSearch.value.trim().toLowerCase()),
  ),
)
async function loadTargets() {
  const [mine, all] = await Promise.all([listMyTasks(), listSpaces()])
  spaces.value = all.filter((s) => !s.archivedAt && (s.adminId === account.account?.id || s.deputy))
  const shared = await Promise.all(
    spaces.value.map(async (space) =>
      (await listTasks(space.id)).map(({ task }) => ({
        key: 'SHARED:' + task.id,
        label: space.name + ' · ' + task.title,
        task,
      })),
    ),
  )
  targetOptions.value = [
    ...mine
      .filter((t) => t.source === 'PRIVATE')
      .map((task) => ({ key: 'PRIVATE:' + task.id, label: '私人 · ' + task.title, task })),
    ...shared.flat(),
  ]
}
async function loadChanges() {
  suggestions.value = await ai.listSuggestions()
}
function resume(change: AiSuggestion) {
  targetSearch.value = ''
  targetKey.value = change.targetTaskType + ':' + change.targetTaskId
  suggestion.value = { ...change, proposedDueAt: change.dueDate || localDate(change.proposedDueAt) }
  selectedFields.value = [...change.changedFields]
  error.value = message.value = ''
}
const noticeKey = 'aicm-notice-' + account.account?.id
const recovered = ref(false)
const stored = ref(false)
function keepText() {
  try {
    if (account.account && raw.value.trim()) sessionStorage.setItem(noticeKey,JSON.stringify([raw.value,sourceDate.value]))
    else sessionStorage.removeItem(noticeKey)
    stored.value = true
  } catch { stored.value = false }
}
function clearText() {
  raw.value = ''
  recovered.value = false
  keepText()
}
watch([raw,sourceDate],keepText,{flush:'sync'})
function hasUnsaved() {
  return !!(image.value || (raw.value.trim() && !stored.value) || analyzing.value || drafts.value.some(isEdited))
}
function warnUnload(e:BeforeUnloadEvent) {
  if(hasUnsaved()){e.preventDefault();e.returnValue=''}
}
onBeforeRouteLeave(() => !account.account || !hasUnsaved() || confirmAction('离开智能录入？','未提交的截图、正在识别的请求或未保存的修改将丢失。','离开页面'))
onMounted(async () => {
  window.addEventListener('beforeunload',warnUnload)
  try {
    const saved = sessionStorage.getItem(noticeKey)
    if (saved) {
      const [text,date] = JSON.parse(saved)
      if (typeof text==='string' && typeof date==='string') {
        raw.value=text
        sourceDate.value=date
        recovered.value=true
      }
    }
  } catch {}
  document.addEventListener('paste', pasteNotice)
  if (account.account)
    await run(async () => {
      await Promise.all([loadDrafts(), loadTargets(), loadChanges()])
      if (typeof route.query.target === 'string') {
        mode.value = 'UPDATE'
        if (targetOptions.value.some((t) => t.key === route.query.target))
          targetKey.value = route.query.target
        else error.value = '该事项已不可用或你没有修改权限，请重新选择。'
      }
    })
})
const activeJob = ref('')
const cancelling = ref(false)
async function cancelJob() {
  const id = activeJob.value
  if (!id || cancelling.value) return
  cancelling.value = true
  try {
    const accepted = await ai.cancelInference(id)
    if (id === activeJob.value && !accepted) message.value = '请求尚未进入识别或已完成，请稍候。'
  } catch {
    if (id === activeJob.value) message.value = '取消请求失败，请重试。'
  } finally {
    cancelling.value = false
  }
}
async function run(action: () => Promise<void>, analyze = false) {
  if (loading.value) return
  loading.value = true
  destinationLink.value = ''
  confirming.value = false
  analyzing.value = analyze
  if (analyze) {
    activeJob.value = crypto.randomUUID()
    elapsed.value = 0
    interval = window.setInterval(() => elapsed.value++, 1000)
  }
  error.value = ''
  message.value = ''
  try {
    await action()
  } catch (e) {
    if (e instanceof Error && e.message.startsWith('已取消识别')) {
      message.value = e.message
      return
    }
    expired.value = e instanceof ai.AiSessionExpired
    error.value = e instanceof Error ? e.message : 'AI请求失败'
    if (mode.value === 'CREATE' && /草稿已.*更新|草稿已被处理|草稿状态已变化/.test(error.value)) {
      confirming.value = true
      await compareDrafts().catch(() => { reviewChanges.value = ['暂时无法比较，请重试。'] })
    }
  } finally {
    clearInterval(interval)
    activeJob.value = ''
    analyzing.value = false
    loading.value = false
  }
}
function localDate(value?: string) {
  if (!value) return value
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value.slice(0, 16)
  const offset = date.getTimezoneOffset() * 60000
  return new Date(date.getTime() - offset).toISOString().slice(0, 19)
}
function useTime(value?: string) {
  return value ? value + 'T00:00' : ''
}
function instant(value?: string) {
  if (value?.length === 10) return value
  if (!value) return undefined
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toISOString()
}
const originals = new Map<string, string>()
function isEdited(d: AiDraft) {
  return JSON.stringify(d) !== originals.get(d.id)
}
async function saveEdits(d: AiDraft) {
  const saved = await ai.updateDraft(d, {
    title: d.title || '',
    requirement: d.requirement,
    dueAt: instant(d.dueAt),
    personHints: d.personHints,
    uncertainFields: d.uncertainFields,
  })
  Object.assign(d, saved, { dueAt: saved.dueDate || localDate(saved.dueAt) })
  originals.set(d.id, JSON.stringify(d))
}
async function loadDrafts() {
  const edits = new Map(drafts.value.filter(isEdited).map((d) => [d.id, d]))
  const incoming = await ai.listDrafts()
  for (const item of incoming) {
    picks[item.id] ??= { mode: 'SINGLE', extra: [], mapping: Object.create(null) }
    if (item.status === 'PENDING' && edits.has(item.id)) continue
    const normalized = { ...item, dueAt: item.dueDate || localDate(item.dueAt) }
    originals.set(item.id, JSON.stringify(normalized))
  }
  drafts.value = incoming.map((d) =>
    d.status === 'PENDING' && edits.has(d.id) ? edits.get(d.id)! : { ...d, dueAt: d.dueDate || localDate(d.dueAt) },
  )
  selected.value = selected.value.filter((id) =>
    drafts.value.some((d) => d.id === id && d.status === 'PENDING'),
  )
}
function useScreenshot(file: File | null) {
  if (loading.value) return
  const problem = file && imageProblem(file)
  if (problem) {
    error.value = problem + (image.value ? ' 仍保留上一张截图。' : '')
    return
  }
  error.value = ''
  if (imagePreview.value) URL.revokeObjectURL(imagePreview.value)
  image.value = file
  imagePreview.value = file ? URL.createObjectURL(file) : ''
  inputMode.value = 'IMAGE'
}
function chooseImage(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (file) useScreenshot(file)
}
function pasteNotice(e: ClipboardEvent) {
  if (loading.value || !account.account || e.defaultPrevented || document.querySelector('dialog[open]')) return
  const target = e.target
  const otherField = target instanceof Element && target !== rawInput.value &&
    !!target.closest('input:not([type=file]), textarea, select, [contenteditable=true], .ai-results-card')
  const file = pastedScreenshot(e.clipboardData?.files, otherField)
  if (!file) return
  e.preventDefault()
  useScreenshot(file)
}
function dropImage(e: DragEvent) {
  if (!e.dataTransfer?.files.length) return
  e.preventDefault()
  const file = e.dataTransfer.files[0]
  if (file) useScreenshot(file)
}
watch([raw, image, sourceDate, inputMode], () => {
  fresh.value = []
}, { flush: 'sync' })
async function extract() {
  const signature = JSON.stringify([
    inputMode.value,
    sourceDate.value,
    inputMode.value === 'TEXT'
      ? raw.value.trim()
      : [image.value?.name, image.value?.size, image.value?.lastModified],
  ])
  if (
    lastInput === signature &&
    !(await confirmAction(
      '再次识别同一条通知？',
      '这条通知刚刚已识别，再次生成可能产生重复草稿。',
      '再次识别',
    ))
  )
    return
  await run(async () => {
    const r =
      inputMode.value === 'TEXT'
        ? await ai.extractText(raw.value, sourceDate.value, activeJob.value)
        : image.value
          ? await ai.extractImage(image.value, sourceDate.value, activeJob.value)
          : null
    activeJob.value = ''
    if (!r) throw new Error('请先选择截图')
    if (!r.success) throw new Error(r.message || '未生成草稿')
    message.value = `已生成 ${r.drafts.length} 条待确认草稿`
    lastInput = signature
    fresh.value = r.drafts.map((d) => d.id)
    try {
      await loadDrafts()
      selected.value = fresh.value.filter((id) => pendingDrafts.value.some((d) => d.id === id))
      await nextTick()
      document.querySelector<HTMLElement>(window.matchMedia('(max-width: 980px)').matches
        ? '.draft-editor.fresh' : '.ai-layout')?.scrollIntoView({ block: 'start' })
    } catch {
      error.value = '草稿已生成，列表刷新失败，请重新打开智能录入，无需再次识别。'
    }
  }, true)
}
async function saveDraft(d: AiDraft) {
  await run(async () => {
    await saveEdits(d)
    message.value = '草稿已保存'
  })
}
async function confirmUncertainty(d: AiDraft, field: string) {
  await run(async () => {
    const previous = d.uncertainFields
    d.uncertainFields = previous.filter((item) => item !== field)
    try {
      await saveEdits(d)
    } catch (e) {
      d.uncertainFields = previous
      throw e
    }
  })
}
async function removeDraft(d: AiDraft) {
  if (
    await confirmAction(
      '删除草稿？',
      '“' + (d.title || '未命名草稿') + '”将被删除，正式事项不受影响。',
      '删除草稿',
    )
  )
    await run(async () => {
      await ai.deleteDraft(d.id)
      await loadDrafts()
    })
}
async function selectSpace() {
  chosenSpace.value = null
  const id = spaceId.value
  if (id)
    await run(async () => {
      const info = await getSpace(id)
      if (spaceId.value === id) chosenSpace.value = info
    })
  for (const entry of Object.values(picks)) {
    entry.extra = []
    entry.mapping = Object.create(null)
  }
}
function removeHint(d: AiDraft, hint: string) {
  d.personHints = d.personHints.filter(name => name !== hint)
  delete picks[d.id].mapping[hint]
}
function executors(d: AiDraft) {
  const choice = picks[d.id]
  return [...new Set([...choice.extra, ...d.personHints.map((h) => choice.mapping[h]).filter(Boolean)])]
}
const assignmentHint = computed(() => {
  if (destination.value === 'PRIVATE') return ''
  if (!chosenSpace.value) return '请选择你管理的空间'
  for (const d of chosenDrafts.value) {
    const count = executors(d).length
    if (picks[d.id].mode === 'SINGLE' ? count !== 1 : count < 2)
      return (
        '「' + d.title + '」请选择' + (picks[d.id].mode === 'SINGLE' ? ' 1 位' : '至少 2 位') + '执行人'
      )
  }
  return ''
})
function duplicateTitles() {
  const keys = new Set<string>()
  const duplicates = new Set<string>()
  function key(title: string | undefined, date?: string) {
    return JSON.stringify([
      (title || '').trim().replace(/\s+/g, '').toLowerCase(),
      date ? Math.floor(Date.parse(date) / 60000) : null,
    ])
  }
  for (const option of targetOptions.value) {
    if (
      destination.value === 'PRIVATE'
        ? option.key.startsWith('PRIVATE:')
        : option.task.spaceId === spaceId.value
    )
      keys.add(key(option.task.title, option.task.dueAt))
  }
  for (const draft of chosenDrafts.value) {
    const k = key(draft.title, draft.dueAt)
    if (keys.has(k)) duplicates.add(draft.title || '无标题')
    keys.add(k)
  }
  return [...duplicates]
}
const reviewChanges = ref<string[]>([])
async function compareDrafts() {
  const incoming = await ai.listDrafts()
  const revised = incoming.filter(item => selected.value.includes(item.id) &&
      drafts.value.some(old => old.id === item.id && old.version !== item.version))
  reviewChanges.value = revised.map(item => {
    const from = drafts.value.find(d => d.id === item.id)!
    const to = item.status !== 'PENDING' ? '已处理' : [item.title, item.requirement, item.dueDate || localDate(item.dueAt)].filter(Boolean).join(' · ')
    return [from.title, from.requirement, from.dueAt].filter(Boolean).join(' · ') + ' → ' + to
  })
}
async function refreshSelection() {
  if (!(await confirmAction('重新载入所选草稿？','将用最新内容替换所选草稿，保留其他输入。请检查人选和截止时间后再次确认。','载入最新版'))) return
  await run(async () => {
    const incoming = await ai.listDrafts()
    drafts.value = drafts.value.flatMap(d => {
      if (!selected.value.includes(d.id)) return [d]
      const item = incoming.find(x => x.id === d.id && x.status === 'PENDING')
      if (!item) return []
      const normalized = { ...item, dueAt: item.dueDate || localDate(item.dueAt) }
      originals.set(d.id, JSON.stringify(normalized))
      return [normalized]
    })
    selected.value = selected.value.filter(id => drafts.value.some(d => d.id === id))
    reviewChanges.value = []
    message.value = '所选草稿已刷新，请重新核对后再确认。'
  })
}
async function confirmSelected() {
  await run(async () => {
    const past = drafts.value.find(d => selected.value.includes(d.id) && d.dueAt && Date.parse(d.dueAt.length===10 ? d.dueAt+'T23:59:59.999+08:00' : d.dueAt) < Date.now())
    if (past) throw new Error('「' + past.title + '」截止时间已过，请修改或清空后再创建。')
    const unresolved = drafts.value.filter(
      (d) => selected.value.includes(d.id) && d.uncertainFields.length,
    )
    if (unresolved.length) throw new Error('请先补充或确认所选草稿中的不确定信息')
    if (assignmentHint.value) throw new Error(assignmentHint.value)
    const duplicates = duplicateTitles()
    if (selected.value.length > 1 && !duplicates.length) {
      const target = destination.value === 'PRIVATE' ? '私人事项' : '共享空间「' + chosenSpace.value?.space.name + '」'
      if (!(await confirmAction(
        '批量创建 ' + selected.value.length + ' 条事项？',
        '将保存到' + target + '。取消后保留草稿，不创建事项。',
        '确认创建',
      ))) return
    }
    if (
      duplicates.length &&
      !(await confirmAction(
        '可能存在重复事项',
        '在同一位置发现标题和截止时间相同的事项「' + duplicates.join('」「') + '」。',
        '仍然创建',
      ))
    )
      return
    for (const d of drafts.value.filter((d) => selected.value.includes(d.id))) {
      if (isEdited(d)) await saveEdits(d)
    }
    confirming.value = true
    const result = await ai.confirmDrafts({
      versions: Object.fromEntries(chosenDrafts.value.map(d => [d.id, d.version])),
      draftIds: selected.value,
      destination: destination.value,
      spaceId: destination.value === 'SHARED' ? spaceId.value : undefined,
      assignments:
        destination.value === 'SHARED'
          ? Object.fromEntries(
              chosenDrafts.value.map((d) => [
                d.id,
                { executionMode: picks[d.id].mode, executorIds: executors(d) },
              ]),
            )
          : undefined,
    }, confirmOnce)
    message.value =
      '已创建 ' +
      result.tasks.length +
      ' 项' +
      (destination.value === 'PRIVATE' ? '私人事项' : '共享事项')
    destinationLink.value =
      destination.value === 'PRIVATE'
        ? '/tasks'
        : '/collaboration?space=' + spaceId.value + '&task=' + result.tasks[0].taskId
    selected.value = []
    drafts.value = drafts.value.filter((d) => !result.tasks.some((t) => t.draftId === d.id))
    try {
      await Promise.all([loadDrafts(), loadTargets()])
    } catch {
      error.value = '创建已成功，列表刷新失败。请直接查看事项。'
    }
  })
}
const selectedFields = ref<string[]>([])
const fieldNames: Record<string, string> = {
  title: '标题',
  requirement: '具体要求',
  dueAt: '截止时间',
  personHints: '人员提示',
}
function resetSuggestion() {
  suggestion.value = null
  selectedFields.value = []
  error.value = message.value = ''
}
watch([targetKey, raw, image, sourceDate, inputMode, mode], resetSuggestion, { flush: 'sync' })
onUnmounted(() => {
  window.removeEventListener('beforeunload',warnUnload)
  document.removeEventListener('paste', pasteNotice)
  if (activeJob.value) void cancelJob()
  clearInterval(interval)
  if (imagePreview.value) URL.revokeObjectURL(imagePreview.value)
})

async function generateSuggestion() {
  resetSuggestion()
  const [targetType, targetTaskId] = targetKey.value.split(':')
  if (!targetType || !targetTaskId) {
    error.value = '请先选择事项'
    return
  }
  await run(async () => {
    const input = { targetType, targetTaskId, sourceMessageDate: sourceDate.value }
    const result =
      inputMode.value === 'TEXT'
        ? await ai.suggestUpdate({ ...input, rawContent: raw.value }, activeJob.value)
        : image.value
          ? await ai.suggestUpdateImage({ ...input, image: image.value }, activeJob.value)
          : null
    activeJob.value = ''
    if (!result) throw new Error('请先选择截图')
    if (!result.success || !result.suggestion) {
      error.value = result.message || '未发现明确变更'
      return
    }
    const change = result.suggestion
    if (change.targetTaskId !== targetTaskId || change.targetTaskType !== targetType) {
      throw new Error('建议与所选事项不一致，请重新生成')
    }
    suggestions.value.unshift(change)
    resume(change)
    await nextTick()
    document.querySelector<HTMLElement>('.suggestion-card')?.scrollIntoView({ block: 'start' })
  }, true)
}

async function apply() {
  const current = suggestion.value
  if (!current || stale.value || !selectedFields.value.length) return
  await run(async () => {
    if (targetKey.value !== current.targetTaskType + ':' + current.targetTaskId)
      throw new Error('目标事项已更换，请重新生成建议')
    const includes = (field: string) => selectedFields.value.includes(field)
    const saved = await ai.updateSuggestion(current, {
      title: includes('title') ? current.proposedTitle : undefined,
      requirement: includes('requirement') ? current.proposedRequirement : undefined,
      dueAt: includes('dueAt') ? instant(current.proposedDueAt) : undefined,
      changedFields: [...selectedFields.value],
    })
    suggestion.value = { ...saved, proposedDueAt: saved.dueDate || localDate(saved.proposedDueAt) }
    suggestions.value = suggestions.value.map((x) => (x.id === saved.id ? saved : x))
    await ai.applySuggestion(saved)
    suggestions.value = suggestions.value.filter((x) => x.id !== saved.id)
    destinationLink.value =
      current.targetTaskType === 'PRIVATE'
        ? '/tasks'
        : '/collaboration?space=' + selectedTarget.value?.spaceId + '&task=' + current.targetTaskId
    suggestion.value = null
    message.value = '已保存选中的修改'
    try {
      await loadTargets()
    } catch {
      error.value = '修改已保存，请刷新列表。'
    }
  })
}
async function discard() {
  const current = suggestion.value
  if (!current) return
  await run(async () => {
    await ai.discardSuggestion(current)
    suggestions.value = suggestions.value.filter((x) => x.id !== current.id)
    resetSuggestion()
    message.value = '已放弃建议，原事项未改变'
  })
}
</script>
<template>
  <main class="workspace-shell ai-page">
    <section v-if="!account.account" class="workspace-login-state">
      <div>
        <h1>登录后使用 AI 助手</h1>
        <RouterLink class="primary-link" to="/account">前往登录</RouterLink>
      </div>
    </section>
    <template v-else
      ><section class="ai-hero">
        <div><h1>智能录入</h1></div>
        <div class="ai-mode-switch">
          <button :disabled="loading" :class="{ active: mode === 'CREATE' }" @click="mode = 'CREATE'">
            从通知创建</button
          ><button :disabled="loading" :class="{ active: mode === 'UPDATE' }" @click="mode = 'UPDATE'">
            更新已有事项{{ visibleChanges.length ? '（' + visibleChanges.length + ' 待核对）' : '' }}
          </button>
        </div>
      </section>
      <p v-if="error" role="alert" class="workspace-alert">
        {{ error }}
        <template v-if="confirming && reviewChanges.length">
          <span v-for="(line,i) in reviewChanges" :key="i" style="display:block;overflow-wrap:anywhere">{{ line }}</span>
          <button class="ghost-button" type="button" :disabled="loading" @click="refreshSelection">核对最新版</button>
        </template>
        <RouterLink v-if="confirming && error.includes('结果尚未确定')" to="/tasks">查看事项</RouterLink>
        <RouterLink v-if="expired" to="/account">重新登录</RouterLink
        ><RouterLink v-else-if="mode === 'CREATE' && !confirming" to="/tasks?create=1">手动新建事项</RouterLink>
      </p>
      <div v-if="message" class="ai-message" role="status">
        {{ message }}　<RouterLink v-if="destinationLink" :to="destinationLink">查看事项</RouterLink>
      </div>
      <section
        class="ai-layout"
        :class="{
          'entry-only': mode === 'CREATE' ? !pendingDrafts.length : !visibleChanges.length && !suggestion,
        }"
      >
        <article class="ai-input-card" @dragover.prevent @drop="dropImage">
          <header>
            <div>
              <h2>{{ mode === 'CREATE' ? (comparing ? '本次通知' : '通知原文') : '选择事项并提交补充通知' }}</h2>
            </div>
            <span class="local-badge">{{ cloud ? 'DeepSeek 云端识别' : '仅本地处理' }}</span>
          </header>
          <template v-if="mode === 'UPDATE'">
            <label class="ai-field"
              >查找事项<input
                type="search"
                v-model="targetSearch"
                :disabled="loading"
                placeholder="输入标题或空间名称"
                @input="targetKey = ''"
            /></label>
            <label class="ai-field"
              >目标事项<select v-model="targetKey" :disabled="loading">
                <option value="">{{ targetGroups.length ? '请选择事项' : '没有匹配的事项' }}</option>
                <optgroup v-for="group in targetGroups" :key="group.key" :label="group.label">
                  <option v-for="t in group.items" :key="t.key" :value="t.key">{{ t.label }}</option>
                </optgroup>
              </select></label
            ></template
          >
          <small v-if="mode === 'UPDATE'">{{
            targetOptions.length
              ? '仅列出私人事项和你管理的空间中的事项。'
              : '暂无可修改的事项，可先创建私人事项。'
          }}</small>
          <p v-if="cloud" class="ai-privacy">
            点击生成后，通知文字或截图及原消息日期会发送给 DeepSeek。{{ mode === 'UPDATE' ? '还会发送所选事项的标题、要求和截止时间。' : '' }}请先遮盖个人信息，勿提交敏感内容。
          </p>
          <div class="input-tabs">
            <button
              :disabled="loading"
              :class="{ active: inputMode === 'TEXT' }"
              @click="inputMode = 'TEXT'"
            >
              通知文字</button
            ><button
              :disabled="loading"
              :class="{ active: inputMode === 'IMAGE' }"
              @click="inputMode = 'IMAGE'"
            >
              通知截图
            </button>
          </div>
          <textarea
            v-if="inputMode === 'TEXT'"
            ref="rawInput"
            aria-label="通知原文"
            v-model="raw"
            :disabled="loading"
            maxlength="4000"
            placeholder="粘贴群通知或邮件内容，也可以直接粘贴截图。"
          ></textarea
          >
          <template v-else>
            <div v-if="imagePreview" class="notice-preview">
              <img :src="imagePreview" alt="待核对的通知截图" />
            </div>
            <div class="picture-tools" :class="{ 'has-picture': imagePreview }">
              <label class="picture-picker">
                <input accept="image/png,image/jpeg" :disabled="loading" type="file" @change="chooseImage" />
                {{ imagePreview ? '更换截图' : '选择截图' }}
              </label>
              <button v-if="imagePreview" type="button" :disabled="loading" @click="useScreenshot(null)">移除截图</button>
              <small v-else>支持 PNG、JPG，最大 5 MB</small>
            </div>
          </template>
          <small v-if="raw && inputMode === 'TEXT' && stored">{{ recovered ? '已恢复上次输入' : '本标签页已暂存原文' }}，退出账号后清除。
            <button class="ghost-button" @click="clearText">清空原文</button>
          </small>
          <p class="paste-tip" v-if="!imagePreview || inputMode === 'TEXT'">可拖入截图或按 <kbd>Ctrl + V</kbd> 粘贴，Mac 使用 <kbd>⌘ + V</kbd>。</p>
          <div class="source-date">
            <label class="ai-field">原消息日期<input v-model="sourceDate" :disabled="loading" type="date" /></label>
            <small>“明天”等相对日期按这一天计算，默认用北京时间的今天。<template v-if="inputMode === 'IMAGE'">请对照截图核对北京时间{{ mode === 'CREATE' ? '和执行人，发信人不一定负责执行' : '' }}。</template></small>
          </div>
          <button
            class="primary-button"
            :disabled="
              loading ||
              (mode === 'UPDATE' && !targetKey) ||
              (inputMode === 'TEXT' ? !raw.trim() : !image)
            "
            @click="mode === 'CREATE' ? extract() : generateSuggestion()"
          >
            {{
              analyzing
                ? '正在识别 · ' + elapsed + ' 秒'
                : loading
                  ? '处理中…'
                  : comparing ? '重新识别'
                  : mode === 'CREATE'
                    ? '生成待确认草稿'
                    : '生成修改建议'
            }}
          </button>
          <button v-if="activeJob" type="button" class="ghost-button" :disabled="cancelling" @click="cancelJob">
            {{ cancelling ? '正在取消…' : '取消识别' }}
          </button>
          <p class="ai-privacy">
            {{
              analyzing
                ? '模型正在处理，请稍候。识别完成后可逐项核对。'
                : '只处理你提交的内容，确认后才会写入事项。'
            }}
          </p>
        </article>
        <article v-if="mode === 'CREATE'" class="ai-results-card">
          <header>
            <div>
              <h2>核对草稿</h2>
            </div>
            <span>{{ pendingDrafts.length }} 条</span>
          </header>
          <div v-if="!pendingDrafts.length" class="ai-empty">
            暂无待确认草稿。已创建的事项可在“我的事项”或对应空间查看。
          </div>
          <p v-if="comparing" class="comparison-note">请对照本次通知，核对标题、截止时间和具体要求。</p>
          <div class="draft-list">
            <section
              v-for="d in pendingDrafts"
              :key="d.id"
              class="draft-editor"
              :class="{ fresh: fresh.includes(d.id) }"
            >
              <header>
                <label
                  ><input
                    v-if="d.status === 'PENDING'"
                    v-model="selected"
                    :disabled="loading"
                    type="checkbox"
                    :value="d.id"
                  />{{ fresh.includes(d.id) ? '本次识别' : '待确认草稿 · ' + new Date(d.createdAt).toLocaleDateString('zh-CN') }}</label
                ><button v-if="d.status === 'PENDING'" class="danger-text" @click="removeDraft(d)">
                  删除
                </button>
              </header>
              <small v-if="isEdited(d)" class="draft-dirty">修改尚未保存，确认创建时会一并保存。</small>
              <label>标题<input v-model="d.title" :disabled="loading" /></label
              ><label
                >截止时间<input
                  v-model="d.dueAt"
                  :type="d.dueDate ? 'date' : 'datetime-local'"
                  step="1"
                  :disabled="loading" /></label
              ><div v-if="d.dueDate">
                <small>原通知只有日期，按北京时间当天截止，未指定时刻。</small>
                <button class="ghost-button" type="button" :disabled="loading" @click="d.dueAt=useTime(d.dueAt); d.dueDate=undefined">补充具体时间</button>
              </div><label>具体要求<textarea v-model="d.requirement" :disabled="loading"></textarea></label>
              <div v-if="d.personHints.length" class="hint-row">
                <strong>人员提示</strong>
                <span v-for="h in d.personHints" :key="h">{{ h }}
                  <button type="button" :disabled="loading" :aria-label="'移除人员提示 ' + h"
                    @click="removeHint(d, h)">移除</button>
                </span>
              </div>
              <div v-if="d.uncertainFields.length" class="uncertain-note">
                <strong>请对照原通知核实</strong>
                <span v-for="field in d.uncertainFields" :key="field"
                  >「{{ fieldNames[field] || field }}」
                  <button
                    v-if="d.status === 'PENDING'"
                    type="button"
                    :disabled="loading"
                    @click="confirmUncertainty(d, field)"
                  >
                    标记已确认
                  </button></span
                >
              </div>
              <details :open="fresh.includes(d.id) && !!d.uncertainFields.length">
                <summary>查看原文依据</summary>
                <p v-if="!d.evidence?.title">缺少标题对应的原文，请对照通知核对。</p>
                <p>{{ d.originalText || (d.imageMediaType ? '来自截图，请对照识别依据核对。' : '原始材料已过保存期，请核对草稿内容。') }}</p>
                <ul>
                  <li v-for="(v, k) in d.evidence" :key="k">
                    <strong>{{ fieldNames[k] || k }}</strong
                    >：{{ v }}
                  </li>
                </ul>
              </details>
              <button v-if="d.status === 'PENDING'" :disabled="loading || !isEdited(d)" class="ghost-button" @click="saveDraft(d)">
                保存草稿修改
              </button>
            </section>
          </div>
          <div v-if="selected.length" class="confirm-panel">
            <strong>创建到 · 已选 {{ selected.length }} 条</strong
            ><label><input v-model="destination" type="radio" value="PRIVATE" />私人事项</label
            ><label
              ><input
                :disabled="!spaces.length || loading"
                v-model="destination"
                type="radio"
                value="SHARED"
              />共享事项</label
            ><small v-if="!spaces.length">管理共享空间后可创建共享事项</small
            ><template v-if="destination === 'SHARED'"
              ><select
                :disabled="loading"
                aria-label="保存到共享空间"
                v-model="spaceId"
                @change="selectSpace"
              >
                <option value="">选择空间</option>
                <option v-for="s in spaces" :key="s.id" :value="s.id">
                  {{ s.name }}
                </option>
              </select>
              <fieldset
                v-for="d in chosenDrafts"
                :key="d.id"
                class="draft-people"
                :disabled="loading || !chosenSpace"
              >
                <legend>{{ d.title }}</legend>
                <select v-model="picks[d.id].mode" :aria-label="d.title + '的执行方式'">
                  <option value="SINGLE">一人负责</option>
                  <option value="MULTI">多人分别完成</option>
                </select>
                <div v-if="d.personHints.length" class="member-picks">
                  <strong>将人员或角色提示对应到成员</strong
                  ><label v-for="hint in d.personHints" :key="hint"
                    >{{ hint
                    }}<select v-model="picks[d.id].mapping[hint]">
                      <option value="">暂不对应</option>
                      <option v-for="m in chosenSpace?.members" :key="m.userId" :value="m.userId">
                        {{ m.username }}
                      </option>
                    </select></label
                  >
                </div>
                <div class="member-picks">
                  <strong>额外选择成员</strong
                  ><label v-for="m in chosenSpace?.members" :key="m.userId"
                    ><input v-model="picks[d.id].extra" type="checkbox" :value="m.userId" />{{
                      m.username
                    }}</label
                  >
                </div>
                <p v-if="chosenSpace">
                  执行人　{{
                    chosenSpace.members
                      .filter((m) => executors(d).includes(m.userId))
                      .map((m) => m.username)
                      .join('、') || '未选择'
                  }}
                </p>
              </fieldset>
              <small v-if="assignmentHint">{{ assignmentHint }}</small> </template
            ><button
              class="primary-button"
              :disabled="loading || !selected.length || !!assignmentHint || remainingChecks > 0"
              @click="confirmSelected"
            >
              {{
                remainingChecks
                  ? '还有 ' + remainingChecks + ' 处需要核对'
                  : '确认创建 ' + selected.length + ' 条事项'
              }}
            </button>
          </div>
        </article>
        <article v-else class="ai-results-card">
          <header><h2>核对修改</h2></header>
          <div class="pending-changes" v-if="visibleChanges.length">
            <strong>{{ targetKey ? '此事项的待核对建议' : '待核对的建议' }}</strong>
            <button
              v-for="{ change, target } in visibleChanges"
              :key="change.id"
              :aria-pressed="suggestion?.id === change.id"
              :disabled="loading"
              @click="resume(change)"
            >
              {{ target.label }} · {{ change.changedFields.map((f) => fieldNames[f]).join('、') }}
              <small>{{ new Date(change.createdAt).toLocaleString() }}</small>
            </button>
          </div>
          <div v-if="!suggestion && !visibleChanges.length" class="ai-empty">
            选择事项并提交通知后，在这里核对修改前后的内容。
          </div>
          <section v-if="suggestion" class="suggestion-card">
            <strong>{{ selectedTarget?.title }}</strong>
            <p v-if="stale" class="workspace-alert">原事项已经变化，请根据最新内容重新生成建议。</p>
            <p v-else>仅保存勾选项。请对照原通知核实日期和时间。</p>
            <fieldset v-for="field in suggestion.changedFields" :key="field" :disabled="loading">
              <legend>
                <label
                  ><input type="checkbox" v-model="selectedFields" :value="field" />{{
                    fieldNames[field]
                  }}</label
                >
              </legend>
              <template v-if="field === 'title'">
                <p>原标题　{{ selectedTarget?.title }}</p>
                <input
                  aria-label="建议标题"
                  maxlength="100"
                  v-model="suggestion.proposedTitle"
                  :disabled="!selectedFields.includes(field)"
                />
              </template>
              <template v-else-if="field === 'dueAt'">
                <p>
                  原截止时间　{{
                    selectedTarget?.dueAt ? new Date(selectedTarget.dueAt).toLocaleString() : '未设置'
                  }}
                </p>
                <div v-if="suggestion.dueDate">
                  <small>当天截止，未指定时刻。</small>
                  <button class="ghost-button" type="button" @click="suggestion.proposedDueAt=useTime(suggestion.proposedDueAt); suggestion.dueDate=undefined">补充具体时间</button>
                </div>
                <input
                  aria-label="建议截止时间"
                  v-model="suggestion.proposedDueAt"
                  :type="suggestion.dueDate ? 'date' : 'datetime-local'"
                  step="1"
                  :disabled="!selectedFields.includes(field)"
                />
              </template>
              <template v-else-if="field === 'requirement'">
                <p>原要求　{{ selectedTarget?.requirement || '未设置' }}</p>
                <textarea
                  aria-label="建议要求"
                  maxlength="2000"
                  v-model="suggestion.proposedRequirement"
                  :disabled="!selectedFields.includes(field)"
                ></textarea>
              </template>
              <small>{{
                suggestion.evidence[field]
                  ? '通知依据　' + suggestion.evidence[field]
                  : '缺少原文依据，请手动核对。'
              }}</small>
            </fieldset>
            <div class="suggestion-actions">
              <button class="ghost-button" :disabled="loading" @click="discard">放弃建议</button>
              <button
                class="primary-button"
                :disabled="loading || stale || !selectedFields.length"
                @click="apply"
              >
                保存选中项（{{ selectedFields.length }}）
              </button>
            </div>
          </section>
        </article>
      </section></template
    >
  </main>
</template>

<style scoped>
.ai-layout { scroll-margin-top: 12px; }
.ai-input-card > textarea { display:block; min-height:175px; margin-bottom:8px; }
.notice-preview { max-height: min(42vh,470px); overflow:auto; margin-top:12px; background:#f4f6f6; }
.notice-preview img { width:100%; display:block; }
.picture-tools { display:flex; flex-direction:column; justify-content:center; align-items:center; gap:10px; min-height:175px; margin:12px 0 8px; border:1px dashed #90ada8; background:var(--wash); }
.picture-tools.has-picture { flex-direction:row; justify-content:flex-start; min-height:0; margin:0; border:none; background:none; }
.picture-picker,.picture-tools button { position:relative; color:var(--accent); cursor:pointer; font-size:14px; padding:7px 10px; background:none; }
.picture-picker { border:1px solid var(--accent); border-radius:4px; }
.has-picture .picture-picker { border:none; padding-left:0; }
.picture-picker:focus-within { outline:2px solid var(--accent); }
.picture-picker input { position:absolute; inset:0; width:100%; opacity:0; cursor:pointer; }
.paste-tip,.comparison-note { margin:6px 0 12px; font-size:13px; color:var(--muted); }
.source-date { display:flex; flex-wrap:wrap; align-items:center; gap:6px 14px; margin:16px 0 4px; }
.source-date label { margin:0; display:flex; align-items:center; white-space:nowrap; }
.source-date input { width:auto; }
.source-date small { flex:1 1 185px; }
.draft-editor details { overflow-wrap:anywhere; }
.draft-dirty { color:#83501a; }
.hint-row span { background:var(--wash); color:var(--ink); overflow-wrap:anywhere; }
.hint-row button { background:none; color:var(--accent); padding:4px; font-size:13px; }
.uncertain-note > span { display:inline-block; }
.draft-editor summary { color:var(--accent); cursor:pointer; }
.draft-editor.fresh > header label { color:var(--accent); font-weight:600; }
@media(min-width:981px) {
  .ai-layout:not(.entry-only) .ai-input-card { position:sticky; top:12px; max-height:calc(100dvh - 24px); overflow:auto; padding-right:5px; }
}
@media(max-width:980px) {
  .draft-editor.fresh {scroll-margin-top:16px}
}
.suggestion-card {
  background: white;
  padding: 16px;
  border-radius: 6px;
}
.suggestion-card fieldset {
  margin: 18px 0;
  padding: 8px 0;
  border: 0;
  border-top: 1px solid #dde2e7;
  min-width: 0;
}
.suggestion-card legend {
  padding-right: 10px;
}
.suggestion-card legend label {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #293848;
  font-size: 14px;
}
.suggestion-card input[type='checkbox'] {
  width: 16px;
  height: 16px;
  margin: 0;
}
.suggestion-card p,
.suggestion-card small {
  display: block;
  margin: 8px 0;
  color: #526070;
  font-size: 13px;
  overflow-wrap: anywhere;
}
.suggestion-card :disabled {
  opacity: 0.65;
}
.suggestion-actions {
  flex-wrap: wrap;
}
.ai-input-card small {
  color: #526070;
  font-size: 13px;
}
</style>
