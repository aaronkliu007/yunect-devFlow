import {recoveryIdentity} from './recoveryIdentity'
export interface MsgFlowRecovery { tenant:string; project:string; id:string }
const storageKey='devflow:msgflow-handoff-recovery'
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i
const segment=(value:unknown):value is string=>typeof value==='string'&&value.length>0&&value.length<=128&&value.trim()===value&&!/[\/\\\u0000-\u001f\u007f]/.test(value)&&value!=='.'&&value!=='..'
function valid(value:unknown):value is MsgFlowRecovery{
 if(!value||typeof value!=='object'||Array.isArray(value))return false
 const v=value as Record<string,unknown>
 return Object.keys(v).length===3&&Object.keys(v).every(key=>['tenant','project','id'].includes(key))&&segment(v.tenant)&&segment(v.project)&&typeof v.id==='string'&&uuid.test(v.id)
}
const same=(a:MsgFlowRecovery,b:MsgFlowRecovery)=>a.tenant===b.tenant&&a.project===b.project&&a.id===b.id
function prefix(token?:string):string|null{
 const identity=token?recoveryIdentity(token):null
 if(!identity||identity.issuer.length>2048||identity.subject.length>255)return null
 return storageKey+':v2:'+encodeURIComponent(JSON.stringify([identity.issuer,identity.subject]))+':'
}
function recordKey(base:string,value:MsgFlowRecovery):string{return base+encodeURIComponent(JSON.stringify([value.tenant,value.project,value.id]))}
function parse(raw:string|null):MsgFlowRecovery|null{if(!raw||raw.length>1024)return null;try{const value:unknown=JSON.parse(raw);return valid(value)?value:null}catch{return null}}
export function readMsgFlowRecovery(token?:string):MsgFlowRecovery|null{try{
 const legacy=parse(sessionStorage.getItem(storageKey));if(legacy)return legacy
 const base=prefix(token);if(!base)return null
 const keys=Array.from({length:localStorage.length},(_,i)=>localStorage.key(i)).filter((key):key is string=>!!key&&key.startsWith(base)).sort()
 for(const key of keys){const value=parse(localStorage.getItem(key));if(value&&recordKey(base,value)===key)return value}
 return null
}catch{return null}}
export function saveMsgFlowRecovery(value:MsgFlowRecovery,token?:string):boolean{try{
 if(!valid(value))return false
 const base=prefix(token),content=JSON.stringify({tenant:value.tenant,project:value.project,id:value.id})
 if(base){const key=recordKey(base,value),existing=localStorage.getItem(key);if(existing!==null&&!same(parse(existing)??{tenant:'',project:'',id:''},value))return false;localStorage.setItem(key,content);return true}
 const raw=sessionStorage.getItem(storageKey),old=parse(raw);if(raw&&(!old||!same(old,value)))return false;sessionStorage.setItem(storageKey,content);return true
}catch{return false}}
export function clearMsgFlowRecovery(value:MsgFlowRecovery,token?:string):boolean{try{
 if(!valid(value))return false
 const base=prefix(token);if(base){const key=recordKey(base,value),stored=parse(localStorage.getItem(key));if(stored&&same(stored,value)){localStorage.removeItem(key);return true}}
 const legacy=parse(sessionStorage.getItem(storageKey));if(!legacy||!same(legacy,value))return false;sessionStorage.removeItem(storageKey);return true
}catch{return false}}
