<script setup lang="ts">
import {computed, onMounted, onUnmounted, ref} from 'vue'
import {steps,type Step} from '../api/privateTasks'
import {confirmAction} from '../views/confirmAction'
import {onBeforeRouteLeave} from 'vue-router'
import {useAccountStore} from '../stores/account'
const account=useAccountStore()
const props=defineProps<{taskId:string;shared?:boolean;manager?:boolean;archived?:boolean;user?:string;
  people?:{userId:string;username:string}[];progress?:number|null;locked?:boolean; mode?:string}>()
const emit=defineEmits<{apply:[number];changed:[]}>()
const items=ref<Step[]>([]), busy=ref(false), error=ref(''), editing=ref<Step>()
const title=ref(''),person=ref('')
const canEdit=computed(()=>!props.archived && (!props.shared || props.manager))
const mine=computed(()=>!props.shared || props.people?.some(p=>p.userId===props.user))
const relevant=computed(()=>items.value.filter(x=>!props.shared || !x.assignee || x.assignee===props.user))
const percent=computed(()=>Math.floor(100*relevant.value.filter(x=>x.done).length/(relevant.value.length||1)))
const done=computed(()=>items.value.filter(x=>x.done).length)
function dirty(){return !!(title.value.trim() || person.value || editing.value)}
defineExpose({dirty})
function warn(e:BeforeUnloadEvent){if(dirty()){e.preventDefault();e.returnValue=''}}
onBeforeRouteLeave(()=>!account.account || !dirty() || confirmAction('离开子任务编辑？','未提交的内容会丢失。','放弃编辑'))
function edit(item?:Step) {
  editing.value=item
  title.value=item?.title||''
  person.value=item?.assignee||''
}
const savingStep=ref('')
let seq=0,timer=0
async function toggle(row:Step){
  savingStep.value=row.id
  try{await run('PATCH',row,{done:!row.done})}
  finally{savingStep.value=''}
}
async function run(method='GET',item?:Step,body?:object){
  if(busy.value)return
  const request=++seq
  if(method!=='GET')busy.value=true
  try{
    const next=await steps(!!props.shared,props.taskId,method,item,body)
    if(seq!==request)return
    items.value=next
    if(method!=='GET'){
      if(method==='POST' || editing.value?.id===item?.id)edit()
      error.value=''
      emit('changed')
    }
  }catch(e){if(request===seq)error.value=(e as Error).message}
  finally{if(request===seq)busy.value=false}
}
function save(){
  if(title.value.trim())void run(editing.value?'PATCH':'POST',editing.value,{title:title.value.trim(),assignee:person.value||null})
}
async function remove(row:Step){
  if(await confirmAction('删除子任务？',row.title,'确认删除'))await run('DELETE',row)
}
async function apply(){
  if(await confirmAction('采用子任务进度？','将我的进度更新为 '+percent.value+'%，后续勾选不会自动改动进度。','应用进度')) emit('apply',percent.value)
}
onMounted(()=>{
  window.addEventListener('beforeunload',warn)
  void run()
  timer=window.setInterval(()=>{if(!document.hidden && !busy.value && !editing.value)void run()},8000)
})
onUnmounted(()=>{seq++;clearInterval(timer);window.removeEventListener('beforeunload',warn)})
</script>

<template>
  <section class="steps" aria-label="子任务">
    <div class="step-summary"><strong>子任务 · {{ done }}/{{ items.length }}</strong>
      <button type="button" @click="run()" :disabled="busy">刷新</button></div>
    <small v-if="busy" role="status">保存中…</small>
    <progress v-if="items.length" :max="items.length" :value="done" aria-label="子任务完成数量"/>
    <div v-for="row in items" :key="row.id" class="step">
      <label>
        <input type="checkbox" :checked="savingStep===row.id?!row.done:row.done" :disabled="busy || archived || !!editing || (!canEdit && (!mine || (!!row.assignee && row.assignee!==user)))"
          @change="toggle(row)"/>
        <span :class="{done:row.done}">{{ row.title }}</span>
        <small v-if="shared">{{ row.assignee ? people?.find(p=>p.userId===row.assignee)?.username || '待改派' : '共同' }}</small>
      </label>
      <button v-if="canEdit" type="button" :disabled="busy||dirty()" @click="edit(row)">编辑</button>
      <button v-if="canEdit" type="button" class="remove" :disabled="busy||!!editing" @click="remove(row)">删除</button>
    </div>
    <form v-if="canEdit" @submit.prevent="save">
      <input :disabled="busy || locked" v-model="title" required maxlength="150" aria-label="子任务标题" placeholder="拆分下一步工作" />
      <select v-if="shared" :disabled="busy || locked" v-model="person" aria-label="子任务负责人">
        <option value="">共同完成</option>
        <option v-for="p in people" :key="p.userId" :value="p.userId">{{ p.username }}</option>
      </select>
      <button class="primary-button" :disabled="busy || locked || !title.trim()">{{ editing?'保存子任务':'添加子任务' }}</button>
      <button v-if="dirty()" type="button" @click="edit()">取消</button>
    </form>
    <small v-else-if="!items.length">还没有子任务</small>
    <div v-if="!archived && mine && relevant.length" class="step-summary">
      <small>{{ shared?'我的分工和共同子任务':'子任务完成比例' }} · {{ percent }}%</small>
      <small v-if="mode==='STEPS'">进度自动同步</small>
      <button v-else-if="mode!=='SIMPLE'" type="button" :disabled="busy || locked || dirty() || percent===progress" @click="apply">应用到我的进度</button>
    </div>
    <p v-if="error" role="alert" class="workspace-alert">{{ error }}</p>
  </section>
</template>
<style scoped>
.steps{padding:14px;background:var(--wash,#f4f7f7);margin:14px 0;border-radius:10px;font-size:14px;text-align:left;min-width:0}
.step,.steps form,.step-summary,.step label{display:flex;align-items:center;flex-wrap:wrap;gap:8px}
.step-summary{justify-content:space-between;color:#153d45}
.step,.steps form,.step-summary{margin:6px 0}
.step{border-bottom:1px solid #dae4e2;padding:6px 0}
.step label,.steps input:not([type=checkbox]){flex:1 1 130px;min-width:0}
.step input[type=checkbox]{width:18px;height:18px;accent-color:#07635e;margin:0}
.steps progress{width:100%;height:6px;accent-color:#07635e}
.steps button:not(.primary-button){color:#05615e;background:transparent;border:0;padding:6px 2px;font-size:13px}
.steps button.remove{color:#9f382b}
.steps button:disabled{opacity:.5}
.steps select{width:auto;max-width:100%}
.step span{overflow-wrap:anywhere;flex:1;min-width:65px}
.step span.done{text-decoration:line-through;color:var(--muted)}
.steps small{color:var(--muted)}
</style>
