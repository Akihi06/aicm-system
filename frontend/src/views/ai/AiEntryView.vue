<template>
  <div class="ai-entry">
    <h2>AI 智能录入</h2>
    <textarea v-model="rawContent" rows="8" placeholder="粘贴课程聊天、邮件、会议纪要等原始内容" />
    <button :disabled="loading || !rawContent.trim()" @click="onParse">
      {{ loading ? '解析中…' : 'AI 解析' }}
    </button>
    <p v-if="fallbackMessage" class="fallback">{{ fallbackMessage }}</p>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { parseText } from '@/api/ai/aiApi'

const router = useRouter()
const rawContent = ref('')
const loading = ref(false)
const fallbackMessage = ref('')

async function onParse() {
  loading.value = true
  fallbackMessage.value = ''
  try {
    const result = await parseText({ rawContent: rawContent.value })
    if (result.success && result.draft) {
      router.push({ name: 'ai-draft-confirm', state: { draft: result.draft } })
    } else {
      fallbackMessage.value = result.message ?? 'AI 暂时不可用，请手动填写事项'
    }
  } finally {
    loading.value = false
  }
}
</script>
