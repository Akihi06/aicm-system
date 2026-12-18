<script setup lang="ts">
import {ref,watch} from 'vue'
import * as api from '../api/collaboration'
import {confirmAction} from '../views/confirmAction'
const props=defineProps<{space:api.Space;user:string}>()
const state=ref<api.Succession>(), note=ref(''), pending=ref(false), error=ref(''), message=ref('')
async function load(){
  try {state.value=await api.succession(props.space.id)}
  catch(e){error.value=(e as Error).message}
}
watch(()=>props.space.id,load,{immediate:true})
async function send(action:string){
  if(pending.value) return
  if(action==='CANCEL' && !await confirmAction('终止本次申请？','所有成员将收到通知。','确认终止')) return
  pending.value=true
  message.value=error.value=''
  try{
    await api.takeover(props.space.id,action,note.value,state.value?.pending?.id)
    note.value=''
    message.value='操作已记录。'
    await load()
  }catch(e){error.value=(e as Error).message}
  finally{pending.value=false}
}
</script>
<template>
  <section class="succession">
    <strong>管理员失联时申请接管</strong>
    <p>主管理员连续 30 天未登录时，成员可申请接管。公示 7 天后由平台复核，期间管理员登录会阻止批准。</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="message" role="status">{{ message }}</p>
    <template v-if="state?.pending">
      <p>{{ state.pending.username }} 申请接管 · 公示截止 {{ new Date(state.pending.reviewAfter).toLocaleString() }}</p>
      <p>{{ state.pending.reason }}</p>
      <p v-if="!state.pending.eligible">原管理员已登录，申请无法批准。</p>
      <p v-for="o in state.pending.opinions" :key="o.username">{{ o.username }} · {{ o.support?'支持':'反对' }} · {{ o.note }}</p>
      <div v-if="user!==state.pending.applicant">
        <textarea v-model.trim="note" aria-label="成员意见" placeholder="填写意见，空间全员可见" maxlength="300" />
        <button class="ghost-button" :disabled="!note || pending" @click="send('SUPPORT')">支持接管</button>
        <button class="ghost-button" :disabled="!note || pending" @click="send('OBJECT')">反对接管</button>
      </div>
      <button v-if="user===state.pending.applicant || user===space.adminId" class="danger-text" :disabled="pending" @click="send('CANCEL')">终止申请</button>
    </template>
    <template v-else-if="state?.mayApply">
      <textarea v-model.trim="note" placeholder="填写申请理由，空间全员可见" aria-label="申请理由" maxlength="500"/>
      <button class="primary-button" :disabled="!note || pending" @click="send('APPLY')">申请接管</button>
    </template>
    <p v-else-if="state">当前没有待处理申请，暂不符合申请条件。</p>
    <button class="ghost-button" :disabled="pending" @click="load">刷新接管状态</button>
  </section>
</template>
<style scoped>
.succession {border-top:1px solid var(--line);margin-top:24px;padding:18px 0;font-size:14px;overflow-wrap:anywhere}
.succession textarea {display:block;width:100%;margin-bottom:8px}
.succession button {margin:4px 8px 4px 0}
</style>
