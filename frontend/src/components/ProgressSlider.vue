<script setup lang="ts">
import { computed, ref } from 'vue'
import ProgressEditor from './ProgressEditor.vue'
import { modes, progressInput } from '../views/progress'
import { progressHistory, type ProgressEvent, type ProgressMode, type ProgressChange } from '../api/privateTasks'
const props = defineProps<{ value?: number | null; label: string; disabled: boolean; taskId:string; mode?:ProgressMode; shared?:boolean; user?:string; version?:number }>()
const emit = defineEmits<{ save: [percent: ProgressChange] }>()
const opened=ref(false)
const dialog=ref<HTMLDialogElement>()
const history=ref<ProgressEvent[]>([])
const modeDraft=ref<ProgressMode>('MANUAL')
const draft=ref(0)
const error=ref('')
const openedVersion=ref<number>()
const stale=computed(()=>openedVersion.value!==props.version)
const previous=computed(()=>{
  const event=history.value[0]
  if(event?.byMe && event.newMode===props.mode && event.newPercent===props.value && event.oldPercent!=null
     && !(event.newMode==='STEPS' && event.oldMode==='STEPS')) return event
})
import { confirmAction } from '../views/confirmAction'
async function dismiss() {
  const dirty = modeDraft.value !== (props.mode || 'MANUAL') || draft.value !== (props.value ?? 0)
  if (!dirty || await confirmAction('放弃进度修改？','本次修改尚未保存。','放弃修改')) dialog.value?.close()
}
async function open(){
  modeDraft.value=props.mode||'MANUAL'
  draft.value=props.value??0
  openedVersion.value=props.version
  history.value=[]
  error.value=''
  opened.value=true
  dialog.value?.showModal()
  try {history.value=await progressHistory(!!props.shared,props.taskId)}
  catch {error.value='进度记录加载失败，请重新打开。'}
}
function save(undo=false){
  if(stale.value || props.disabled) return
  const evt=previous.value
  const next=undo && evt ? progressInput(evt.oldMode,evt.oldPercent!) : progressInput(modeDraft.value,draft.value)
  dialog.value?.close()
  if(next.progressMode!==props.mode || (next.progressMode!=='STEPS' && next.progressPercent!==props.value))
    emit('save',next)
}
function describe(mode:ProgressMode,value:number|null){
  return modes[mode]+' '+(value==null?'待填':value+'%')
}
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
      <button type="button" class="progress-open" :aria-label="'调整进度和查看记录 · '+(label.endsWith('进度')?label.slice(0,-2):label)" :disabled="disabled" @click="open">
        {{ mode==='STEPS'?'自动 · ':mode==='SIMPLE'?'简单 · ':'' }}<strong>{{ (preview ?? value) == null ? '进度待填' : (preview ?? value) + '%' }}</strong> ✎
      </button>
    </div>
    <progress v-if="mode==='STEPS'" :aria-label="label+'（自动）'" :value="value??0" max="100"/>
    <input v-else-if="mode!=='SIMPLE'" type="range" min="0" max="100" step="1" :value="preview ?? value ?? 0"
      :aria-label="label" :disabled="disabled"
      @input="preview = ($event.target as HTMLInputElement).valueAsNumber"
      @pointercancel="preview = undefined"
      @change="commit($event.target as HTMLInputElement)" />
    <Teleport to="body">
      <dialog ref="dialog" @cancel.prevent="dismiss" @close="opened=false" class="progress-panel" aria-label="调整进度和查看记录">
        <form @submit.prevent="save()">
          <h3>{{ label }}</h3>
          <ProgressEditor v-if="opened" :task-id="taskId" :user="user" :shared="shared" v-model:mode="modeDraft" v-model:percent="draft"/>
          <p v-if="opened && stale" role="alert">进度有更新，请关闭后重新打开。</p>
          <footer>
            <button class="ghost-button" type="button" @click="dismiss">取消</button>
            <button class="primary-button" :disabled="disabled || stale">保存进度</button>
          </footer>
        </form>
        <div class="history-head"><strong>我的进度记录</strong>
          <button v-if="previous" type="button" :disabled="stale||disabled" class="progress-open" @click="save(true)">撤销上次调整</button>
        </div>
        <small v-if="!history.length">{{error||'暂无记录'}}</small>
        <small v-else-if="history[0]?.newMode==='STEPS'">自动进度随子任务变化。要撤销勾选，请回到子任务列表。</small>
        <div v-for="(event,i) in history" :key="i" class="event">
          <span>{{ describe(event.oldMode,event.oldPercent) }} → {{ describe(event.newMode,event.newPercent) }}</span>
          <small>{{ new Date(event.at).toLocaleString('zh-CN') }}{{event.byMe?'':' · 分工或子任务变动'}}</small>
        </div>
      </dialog>
    </Teleport>
  </div>
</template>
<style scoped>
.progress-open{color:var(--accent);border:0;background:none;padding:3px;cursor:pointer;font:inherit}
.progress-open:hover{text-decoration:underline}
.private-progress progress{accent-color:var(--accent);width:100%;height:8px;min-width:0}
.progress-panel{box-sizing:border-box;width:min(420px,94vw);max-height:87dvh;overflow:auto;color:var(--ink);border:0;border-radius:12px;padding:clamp(15px,4vw,24px);font-size:14px;overflow-wrap:anywhere}
.progress-panel::backdrop{background:#0d213561}
.progress-panel h3{margin:0 0 16px}
.progress-panel footer,.history-head{display:flex;justify-content:flex-end;align-items:center;gap:10px;margin:16px 0}
.history-head{justify-content:space-between;border-top:1px solid #dde5ea;padding-top:14px}
.event{display:grid;gap:4px;margin-top:12px}
.progress-panel small{color:var(--muted)}
</style>
