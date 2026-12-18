<script setup lang="ts">
import {computed} from 'vue'
import {day} from '../domain/taskFilters'
const props=defineProps<{month:string; selected:string; counts:Record<string,number>;now:number}>()
const emit=defineEmits<{select:[date:string];move:[date:string]}>()
const today=computed(()=>day(props.now))
const first=computed(()=>new Date(props.month+'T00:00:00Z'))
function shift(n:number){
  const d=new Date(first.value)
  d.setUTCMonth(d.getUTCMonth()+n)
  return d.toISOString().slice(0,10)
}
const dates=computed(()=>Array.from({length:(Date.parse(shift(1))-first.value.getTime())/86400000},
  (_,i)=>props.month.slice(0,8)+String(i+1).padStart(2,'0')))
</script>
<template>
  <section class="month" aria-label="截止日历">
    <header>
      <strong>{{ month.slice(0,4) }} 年 {{ Number(month.slice(5,7)) }} 月</strong>
      <button type="button" @click="emit('move',shift(-1))" aria-label="上个月">‹</button>
      <button type="button" @click="emit('move',today.slice(0,8)+'01');emit('select',today)">今天</button>
      <button type="button" @click="emit('move',shift(1))" aria-label="下个月">›</button>
    </header>
    <div class="grid">
      <span v-for="d in '一二三四五六日'" :key="d">{{d}}</span>
      <button v-for="(date,i) in dates" :key="date" type="button"
        :style="i===0?{gridColumnStart:(first.getUTCDay()+6)%7+1}:{}"
        :aria-pressed="date===selected" :aria-label="date+' 截止 '+(counts[date]||0)+' 项'"
        :aria-current="date===today?'date':undefined" @click="emit('select',date===selected?'':date)">
        {{i+1}}<small v-if="counts[date]">{{ counts[date] }} 项</small>
      </button>
    </div>
    <footer>
      <button type="button" :aria-pressed="!selected" @click="emit('select','')">整月</button>
      <span>{{ selected || '本月' }} · 按北京时间及当前筛选统计，无截止时间的事项请看列表。</span>
    </footer>
  </section>
</template>
<style scoped>
.month{border:1px solid #cddedb;border-radius:14px;padding:clamp(8px,2vw,20px);margin:16px 0}
header,footer{display:flex;align-items:center;gap:8px}
header strong{margin-right:auto}
.grid{display:grid;grid-template-columns:repeat(7,minmax(0,1fr));gap:4px;margin:12px 0;text-align:center}
.grid span,footer span{font-size:12px;color:var(--muted)}
button{cursor:pointer;min-width:36px;min-height:34px;border:1px solid transparent;border-radius:7px;background:#f2f7f6;color:#163d3b;padding:4px 9px;font:inherit}
.grid button{min-height:52px;min-width:0;padding:3px 0;font-size:14px;display:grid;align-content:center}
small{display:block;font-size:11px;color:#00685b;font-weight:650}
button:hover,button[aria-current=date]{border-color:#04786c}
button[aria-pressed=true]{background:#075955;color:white}
button[aria-pressed=true] small{color:#defff2}
footer button{flex-shrink:0;font-size:13px}
</style>
