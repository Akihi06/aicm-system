<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { steps, type ProgressMode, type Step } from '../api/privateTasks'
import { modes, personalSteps, fromSteps } from '../views/progress'
const props=defineProps<{taskId?:string; shared?:boolean; user?:string}>()
const mode=defineModel<ProgressMode>('mode',{required:true})
const percent=defineModel<number>('percent',{required:true})
const rows=ref<Step[]>([])
const state=ref('')
const automatic=computed(()=>fromSteps(rows.value))
watch(()=>[mode.value,props.taskId,props.user], async (_,__,cleanup)=>{
  if(mode.value!=='STEPS') return
  let active=true
  cleanup(()=>active=false)
  rows.value=[]
  state.value=''
  if(!props.taskId) return
  state.value='正在核对子任务…'
  try {
    const list=await steps(!!props.shared,props.taskId)
    if(active){rows.value=personalSteps(list,props.user);state.value=''}
  } catch { if(active) state.value='暂时无法预览，保存时会重新计算。' }
},{immediate:true})
const manualDraft=ref(percent.value)
function switchMode(next:ProgressMode){
  if(mode.value==='MANUAL') manualDraft.value=percent.value
  if(next==='MANUAL') percent.value=manualDraft.value
  if(next==='SIMPLE' && percent.value!==100) percent.value=0
  mode.value=next
}
</script>
<template>
  <section class="progress-edit" aria-label="我的进度">
    <div class="mode-row"><strong>我的进度</strong>
      <select :value="mode" aria-label="进度模式" @change="switchMode(($event.target as HTMLSelectElement).value as ProgressMode)">
        <option v-for="(text,key) in modes" :key="key" :value="key">{{ text }}</option>
      </select>
    </div>
    <template v-if="mode==='MANUAL'">
      <div class="mode-row">
        <input type="range" min="0" max="100" step="1" v-model.number="percent" aria-label="调整进度">
        <input required type="number" min="0" max="100" step="1" inputmode="numeric" v-model.number="percent" aria-label="进度百分比">%
      </div>
      <div class="quick"><button v-for="n in [0,25,50,75,100]" :key="n" :aria-pressed="percent===n" type="button" @click="percent=n">{{ n }}%</button></div>
      <small>0% 未开始 · 1% 到 99% 进行中 · 100% 已完成</small>
    </template>
    <label v-else-if="mode==='SIMPLE'" class="simple"><input type="checkbox" :checked="percent===100" @change="percent=percent===100?0:100">已完成（{{percent}}%）</label>
    <template v-else>
      <strong>{{state || ('已完成 '+rows.filter(x=>x.done).length+' / '+rows.length+' · '+automatic+'%')}}</strong>
      <small>{{ shared?'只计算分给我的和共同的子任务。':'' }}按完成比例向下取整，全部勾选即完成。没有子任务时为 0%。</small>
    </template>
  </section>
</template>
<style scoped>
.progress-edit{display:grid;gap:10px;min-width:0;font-size:14px;color:var(--ink)}
.mode-row,.progress-edit .simple,.quick{display:flex;gap:8px;align-items:center;min-width:0}
.mode-row strong{margin-right:auto;white-space:nowrap}
.progress-edit select,.progress-edit input[type=number]{border:1px solid #cad9df;padding:6px;border-radius:6px;background:white;color:inherit;font:inherit;width:auto;max-width:70%}
.progress-edit input[type=number]{width:68px}
.progress-edit input[type=checkbox]{width:18px;height:18px;accent-color:var(--accent)}
.progress-edit input[type=range]{flex:1;min-width:0;width:0;height:26px;padding:0;accent-color:var(--accent)}
.quick button{flex:1;min-width:0;border:1px solid #d0dddf;border-radius:6px;background:white;color:var(--accent);padding:8px 0;font-size:13px}
.quick button[aria-pressed=true]{background:var(--accent);color:white}
small{color:var(--muted);line-height:1.6}
</style>
