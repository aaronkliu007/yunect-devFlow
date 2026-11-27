import {onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from './api/workflow'
import type {ProjectSelection} from './types'

export function useObjectNumbers(options:{enabled:()=>boolean;token:()=>string;selection:()=>ProjectSelection|null|undefined;ids:()=>string[];resource:'requirements'|'work-items'|'test-cases'|'design-artifacts';denied:(status:number)=>void}){
 const numbers=ref<Record<string,number>>({}),unavailable=ref(false);let generation=0
 watch(()=>[options.enabled(),options.token(),options.selection()?.tenant,options.selection()?.project,JSON.stringify(options.ids())],async()=>{
  const seq=++generation,scope=options.selection(),ids=Array.from(new Set(options.ids()));numbers.value={};unavailable.value=false
  if(!options.enabled()||!scope||!ids.length)return
  const base=`/api/v1/tenants/${encodeURIComponent(scope.tenant)}/projects/${encodeURIComponent(scope.project)}/${options.resource}/public-numbers`,parts:string[][]=[]
  for(let i=0;i<ids.length;i+=100)parts.push(ids.slice(i,i+100))
  try{const pages=await Promise.all(parts.map(part=>{const query=new URLSearchParams();query.set('ids',part.join(','));return workflowRequest<Record<string,number>>(options.token(),`${base}?${query}`)}));if(seq!==generation)return;const result:Record<string,number>={};for(const page of pages)for(const [id,value] of Object.entries(page))if(ids.includes(id)&&Number.isSafeInteger(value)&&value>0)result[id]=value;numbers.value=result;unavailable.value=ids.some(id=>!result[id])}catch(e){if(seq!==generation)return;numbers.value={};if(e instanceof WorkflowError&&[401,403].includes(e.status))options.denied(e.status);else unavailable.value=true}
 },{immediate:true})
 onBeforeUnmount(()=>generation++)
 return {numbers,unavailable}
}
