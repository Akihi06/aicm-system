<script setup lang="ts">
import { ref } from 'vue'
const props = defineProps<{ value?: number | null; label: string; disabled: boolean }>()
const emit = defineEmits<{ save: [percent: number] }>()
const preview = ref<number>()
function commit(input: HTMLInputElement) {
  const next = input.valueAsNumber
  preview.value = undefined
  input.value = String(props.value ?? 0)
  if (next !== props.value) emit('save', next)
}
</script>

<template>
  <div class="private-progress">
    <div>
      <span><slot /></span>
      <strong>{{ (preview ?? value) == null ? '进度待填' : (preview ?? value) + '%' }}</strong>
    </div>
    <input type="range" min="0" max="100" step="1" :value="value ?? 0"
      :aria-label="label" :disabled="disabled"
      @input="preview = ($event.target as HTMLInputElement).valueAsNumber"
      @pointercancel="preview = undefined"
      @change="commit($event.target as HTMLInputElement)" />
  </div>
</template>
