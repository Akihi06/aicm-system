import { steps, type ProgressChange, type ProgressInput, type ProgressMode, type Step } from '../api/privateTasks'
import { confirmAction } from './confirmAction'

export const modes = { SIMPLE:'简单', MANUAL:'手动', STEPS:'子任务自动计算' }
export function personalSteps(items:Step[],user?:string) {
  return items.filter(item=>!item.assignee || item.assignee===user)
}
export function fromSteps(items:Step[]) {
  return items.length ? Math.floor(100*items.filter(i=>i.done).length/items.length) : 0
}
export function progressInput(mode:ProgressMode, percent:number):ProgressInput {
  return mode==='STEPS'?{progressMode:mode}:{progressMode:mode,progressPercent:percent}
}
export async function confirmProgress(value:ProgressChange,id:string,shared=false,user?:string) {
  if(value!==100 && !(typeof value==='object' && value.progressPercent===100)) return value
  const pending=personalSteps(await steps(shared,id),user).filter(i=>!i.done).length
  if(!pending) return value
  const ok=await confirmAction('还有 '+pending+' 项子任务未完成',
    '继续后将把你的进度设为 100%，子任务的勾选状态保持不变。','仍然完成')
  if(!ok) return null
  return { ...(typeof value==='object'?value:{progressPercent:100}), confirmIncomplete:true }
}
