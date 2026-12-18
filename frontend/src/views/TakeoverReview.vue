<script setup lang="ts">
import {ref,onMounted} from 'vue'
import {takeovers,reviewTakeover,type Takeover} from '../api/collaboration'
import {confirmAction} from './confirmAction'
const requests=ref<Takeover[]>([])
const reasons=ref<Record<string,string>>({})
const loading=ref(false), error=ref(''), message=ref('')
async function refresh(){
  loading.value=true
  error.value=''
  try { requests.value=await takeovers() }
  catch(e){error.value=(e as Error).message}
  finally{loading.value=false}
}
async function decide(item:Takeover,accept:boolean) {
  const reason=reasons.value[item.id]?.trim()
  if(!reason || loading.value) return
  if(!await confirmAction(accept?'批准管理权接管？':'驳回接管申请？',
    item.name+' · '+item.username+(accept?' 将接任主管理员，原管理员保留普通成员身份。':' 的申请将结束。'),'确认处理'))return
  error.value=message.value=''
  loading.value=true
  try {
    await reviewTakeover(item,accept,reason)
    message.value='复核已记录，空间成员将收到通知。'
    await refresh()
  } catch(e){error.value=(e as Error).message}
  finally{loading.value=false}
}
onMounted(refresh)
</script>
<template>
  <main class="desk management-page">
    <div class="page-line"><h1>空间接管 · {{ requests.length }}</h1>
      <button class="ghost-button" :disabled="loading" @click="refresh">刷新</button></div>
    <p>须核实管理员连续 30 天未登录，公示满 7 天后才能批准。请结合成员意见人工复核。</p>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="!loading && !error && !requests.length">暂无接管申请。</p>
    <article v-for="r in requests" :key="r.id" class="desk-row">
      <h2>{{ r.name }} · {{ r.username }} 申请接管</h2>
      <p>{{ r.reason }}</p><p>公示截止 {{ new Date(r.reviewAfter).toLocaleString() }}</p>
      <p v-if="!r.eligible" class="error">主管理员已恢复活动，不能批准。</p>
      <p v-for="o in r.opinions" :key="o.username">{{ o.username }} · {{ o.support?'支持':'反对' }} · {{ o.note }}</p>
      <p v-if="!r.opinions.length">暂无成员意见</p>
      <label>复核说明<textarea v-model.trim="reasons[r.id]" maxlength="500" /></label>
      <div class="space-actions">
        <button class="primary-button" :disabled="loading || !reasons[r.id] || !r.eligible || Date.parse(r.reviewAfter)>Date.now()" @click="decide(r,true)">批准接管</button>
        <button class="ghost-button" :disabled="loading || !reasons[r.id]" @click="decide(r,false)">驳回申请</button>
      </div>
    </article>
  </main>
</template>
