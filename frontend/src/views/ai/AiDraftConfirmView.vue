<template>
  <div class="ai-confirm">
    <h2>确认 AI 草稿</h2>
    <form @submit.prevent="onConfirm">
      <label>标题<input v-model="form.title" required maxlength="50" /></label>
      <label>描述<textarea v-model="form.description" rows="4" /></label>
      <label>截止时间<input v-model="form.dueDate" type="datetime-local" /></label>
      <label>执行人提示<input v-model="form.assigneeHint" /></label>
      <button type="submit" :disabled="submitting">确认写入</button>
    </form>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { confirmDraft } from '@/api/ai/aiApi'
import type { AiDraft } from '@/api/ai/aiTypes'

const router = useRouter()
const state = history.state as { draft?: AiDraft }
const form = reactive<AiDraft>({
  title: state.draft?.title ?? '',
  description: state.draft?.description ?? '',
  dueDate: state.draft?.dueDate ?? '',
  assigneeHint: state.draft?.assigneeHint ?? '',
  tags: state.draft?.tags ?? [],
  confidence: state.draft?.confidence ?? null,
})
const submitting = ref(false)

async function onConfirm() {
  submitting.value = true
  try {
    await confirmDraft(form)
    router.push({ name: 'my-tasks' })
  } finally {
    submitting.value = false
  }
}
</script>
