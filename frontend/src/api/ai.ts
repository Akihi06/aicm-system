import { createOnce, UnknownResult } from './createOnce'
import { sessionFetch } from './session'
import type { ExecutionMode } from './collaboration'
import { csrfHeaders } from './csrf'
export interface AiDraft { id:string;inputId:string;dueDate?:string;inputType:'TEXT'|'IMAGE';originalText?:string;imageMediaType?:string;title?:string;requirement?:string;dueAt?:string;personHints:string[];uncertainFields:string[];evidence:Record<string,string>;status:'PENDING'|'CREATED';formalTaskId?:string;formalTaskType?:string;version:number;createdAt:string;updatedAt:string }
export interface ExtractionResult { inputId:string;success:boolean;drafts:AiDraft[];message?:string;code?:string }
export interface AiSuggestion { id:string;inputId:string;dueDate?:string;targetTaskId:string;targetTaskType:'PRIVATE'|'SHARED';baseVersion:number;proposedTitle?:string;proposedRequirement?:string;proposedDueAt?:string;changedFields:string[];evidence:Record<string,string>;status:'PENDING'|'APPLIED'|'DISCARDED';version:number;createdAt:string;updatedAt:string }
export interface SuggestionResult { inputId:string;success:boolean;suggestion?:AiSuggestion;message?:string;code?:string }
export class AiSessionExpired extends Error {
  constructor() {
    super('登录已失效，未提交本次操作。请保留原通知，重新登录后再试。')
  }
}
interface Envelope<T>{data:T;traceId:string}
async function request<T>(url:string,init?:RequestInit):Promise<T>{const response=await sessionFetch(url,{...init,credentials:'include',headers:{Accept:'application/json',...(init?.body&&!(init.body instanceof FormData)?{'Content-Type':'application/json'}:{}),...csrfHeaders(init?.method),...init?.headers}});if(response.status===401)throw new AiSessionExpired();if(response.status>=500 && url.endsWith("/drafts/confirm")) throw new UnknownResult("服务暂时不可用，请稍后重试");if(!response.ok){const error=await response.json().catch(()=>({})) as {message?:string};throw new Error(error.message||`请求失败：${response.status}`)}return((await response.json())as Envelope<T>).data}
export const extractText=(rawContent:string,sourceMessageDate?:string,job?:string)=>request<ExtractionResult>('/api/v1/ai/extract/text',{method:'POST',headers:job?{'X-AI-Request':job}:{},body:JSON.stringify({rawContent,sourceMessageDate:sourceMessageDate||null})})
export const extractImage=(image:File,sourceMessageDate?:string,job?:string)=>{const form=new FormData();form.append('image',image);if(sourceMessageDate)form.append('sourceMessageDate',sourceMessageDate);return request<ExtractionResult>('/api/v1/ai/extract/image',{method:'POST',headers:job?{'X-AI-Request':job}:{},body:form})}
export const listDrafts=()=>request<AiDraft[]>('/api/v1/ai/drafts')
export const updateDraft=(draft:AiDraft,input:{title:string;requirement?:string;dueAt?:string;personHints:string[];uncertainFields:string[]})=>request<AiDraft>(`/api/v1/ai/drafts/${draft.id}`,{method:'PATCH',headers:{'If-Match':String(draft.version)},body:JSON.stringify(input)})
export const deleteDraft=(id:string)=>request<{deleted:boolean}>(`/api/v1/ai/drafts/${id}`,{method:'DELETE'})
export const confirmDrafts=(input:{draftIds:string[];versions:Record<string,number>;destination:'PRIVATE'|'SHARED';spaceId?:string;executionMode?:ExecutionMode;executorIds?:string[];assignments?:Record<string,{executionMode:ExecutionMode;executorIds:string[]}>},submit=createOnce())=>submit(JSON.stringify(input), key=>request<{batchId:string;tasks:{draftId:string;taskId:string;taskType:string}[]}>('/api/v1/ai/drafts/confirm',{method:'POST',headers:{'Idempotency-Key':key},body:JSON.stringify(input)}))
export const suggestUpdate=(input:{targetType:string;targetTaskId:string;rawContent:string;sourceMessageDate?:string},job?:string)=>request<SuggestionResult>('/api/v1/ai/suggestions',{method:'POST',headers:job?{'X-AI-Request':job}:{},body:JSON.stringify(input)})
export const suggestUpdateImage=(input:{targetType:string;targetTaskId:string;image:File;sourceMessageDate?:string},job?:string)=>{const form=new FormData();form.append('targetType',input.targetType);form.append('targetTaskId',input.targetTaskId);form.append('image',input.image);if(input.sourceMessageDate)form.append('sourceMessageDate',input.sourceMessageDate);return request<SuggestionResult>('/api/v1/ai/suggestions/image',{method:'POST',headers:job?{'X-AI-Request':job}:{},body:form})}
export const updateSuggestion=(suggestion:AiSuggestion,input:{title?:string;requirement?:string;dueAt?:string;changedFields:string[]})=>request<AiSuggestion>(`/api/v1/ai/suggestions/${suggestion.id}`,{method:'PATCH',headers:{'If-Match':String(suggestion.version)},body:JSON.stringify(input)})
export const applySuggestion=(suggestion:AiSuggestion)=>request<unknown>(`/api/v1/ai/suggestions/${suggestion.id}/apply`,{method:'POST',headers:{'If-Match':String(suggestion.version)}})
export const discardSuggestion=(suggestion:AiSuggestion)=>request<{discarded:boolean}>(`/api/v1/ai/suggestions/${suggestion.id}`,{method:'DELETE',headers:{'If-Match':String(suggestion.version)}})
export const listSuggestions = () => request<AiSuggestion[]>('/api/v1/ai/suggestions')
export const cancelInference = (id: string) =>
  request<boolean>('/api/v1/ai/requests/' + encodeURIComponent(id), { method: 'DELETE' })
