import {computed,ref,watch,type ComputedRef} from 'vue'
import {WorkflowError,workflowRequest} from './api/workflow'

type Person={actorIssuer:string;actorSubject:string}
const localIssuer='https://devflow.local.invalid'
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

export function useProjectMemberNames(scope:ComputedRef<{token:string;tenant:string;project:string;enabled:boolean;people:Person[]}>, denied:(status:number)=>void) {
 const names=ref<Record<string,string>>({}),state=ref<'loading'|'ready'|'error'>('ready'),retryVersion=ref(0)
 const ids=computed(()=>[...new Set(scope.value.people.filter(p=>p && p.actorIssuer===localIssuer && typeof p.actorSubject==='string' && uuid.test(p.actorSubject)).map(p=>p.actorSubject))].sort())
 watch(()=>[scope.value.token,scope.value.tenant,scope.value.project,scope.value.enabled,ids.value.join(','),retryVersion.value] as const,async([token,tenant,project,enabled],_old,onCleanup)=>{
  let live=true;onCleanup(()=>{live=false});names.value={};state.value='ready'
  if(!enabled||!token||!ids.value.length)return
  state.value='loading';const wanted=[...ids.value],found:Record<string,string>={}
  try{for(let i=0;i<wanted.length;i+=100){const batch=wanted.slice(i,i+100);const result=await workflowRequest<Record<string,string>>(token,`/api/v1/tenants/${encodeURIComponent(tenant)}/projects/${encodeURIComponent(project)}/members/local-names`,'POST',{ids:batch});if(!live)return;if(!result||Array.isArray(result)||typeof result!=='object')throw Error('invalid names');for(const id of batch){const value=result[id];if(value!==undefined && (typeof value!=='string'||!value.trim()))throw Error('invalid name');if(value)found[id]=value}}
   if(live){names.value=found;state.value='ready'}
  }catch(e){if(!live)return;state.value='error';if(e instanceof WorkflowError && [401,403].includes(e.status))denied(e.status)}
 },{immediate:true})
 function label(person:Person):string {
  if(person.actorIssuer!==localIssuer)return person.actorSubject
  const name=names.value[person.actorSubject]
  if(!name)return state.value==='loading'?'名称加载中':state.value==='error'?'名称暂不可用':'成员不可用'
  return Object.values(names.value).filter(value=>value===name).length>1 ? `${name} · ${person.actorSubject.slice(-6)}` : name
 }
 function retry():void{if(state.value==='error'&&scope.value.enabled)retryVersion.value++}
 return {label,state,retry}
}
