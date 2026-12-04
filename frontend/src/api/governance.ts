interface Envelope<T>{data:T;traceId:string}
async function request<T>(url:string,init?:RequestInit):Promise<T>{const r=await fetch(url,{...init,credentials:'include',headers:{Accept:'application/json',...(init?.body&&!(init.body instanceof FormData)?{'Content-Type':'application/json'}:{}),...init?.headers}});if(!r.ok){const e=await r.json().catch(()=>({}))as{message?:string};throw new Error(e.message||`请求失败：${r.status}`)}return((await r.json())as Envelope<T>).data}
export interface Report{report_id:string;space_id:string;target_type:string;target_id:string;category:string;expected_action:string;priority:string;priority_reason?:string;report_status:string;actual_action?:string;review_reason?:string;created_at:string;same_target_count?:number;description_text?:string;evidence_snapshot_json?:string}
export interface Action{action_id:string;report_id:string;action_type:string;action_status:string;result_text:string;created_at:string;appeal_id?:string;appeal_status?:string;recovery_result?:string}
export interface Appeal{appeal_id:string;action_id:string;appellant_id:string;reason_text:string;appeal_status:string;created_at:string;action_type:string;result_text:string;original_reviewer:string;original_reason:string}
export const getRole=()=>request<{systemAdmin:boolean}>('/api/v1/governance/me')
export const listMyReports=()=>request<Report[]>('/api/v1/governance/reports/mine')
export const listMyActions=()=>request<Action[]>('/api/v1/governance/actions/mine')
export const submitReport=(input:{spaceId:string;targetType:string;targetId:string;category:string;description:string;expectedAction:string},file?:File|null)=>{if(!file)return request<Report>('/api/v1/governance/reports',{method:'POST',body:JSON.stringify(input)});const f=new FormData();Object.entries(input).forEach(([k,v])=>f.append(k,v));f.append('attachment',file);return request<Report>('/api/v1/governance/reports-with-attachment',{method:'POST',body:f})}
export const submitAppeal=(actionId:string,reason:string)=>request<Record<string,unknown>>('/api/v1/governance/appeals',{method:'POST',body:JSON.stringify({actionId,reason})})
export const listPendingReports=()=>request<Report[]>('/api/v1/governance/admin/reports')
export const reviewReport=(id:string,input:{decision:string;action?:string;reason:string;malicious?:boolean;restrictionDays?:number;maliciousEvidence?:string})=>request<Report>(`/api/v1/governance/admin/reports/${id}/review`,{method:'POST',body:JSON.stringify(input)})
export const listPendingAppeals=()=>request<Appeal[]>('/api/v1/governance/admin/appeals')
export const reviewAppeal=(id:string,decision:string,reason:string)=>request<Record<string,unknown>>(`/api/v1/governance/admin/appeals/${id}/review`,{method:'POST',body:JSON.stringify({decision,reason})})
