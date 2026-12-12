<script setup lang="ts">
import {onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type CaseVersion={id:string;version:number;title:string;steps:string;expected:string}
const props=defineProps<{accessToken:string;selection:ProjectSelection;caseId:string;version:number;active:boolean;blocked?:boolean;autoCheck?:boolean;currentCase?:Pick<CaseVersion,'title'|'steps'|'expected'>}>()
const emit=defineEmits<{'access-denied':[status:number]}>()
const latest=ref<CaseVersion|null>(null),show=ref(false),busy=ref(false),error=ref(''),manual=ref(false);let generation=0,autoAttempt=''
watch(()=>[props.accessToken,props.selection.tenant,props.selection.project,props.caseId,props.version,props.active],()=>{generation++;autoAttempt='';latest.value=null;show.value=false;busy.value=false;error.value=''},{flush:'sync'})
watch(()=>[props.autoCheck,props.active,props.blocked,props.accessToken,props.selection.tenant,props.selection.project,props.caseId,props.version,busy.value],()=>{
 if(!props.autoCheck || !props.active || props.blocked || !props.accessToken || !props.caseId || !Number.isSafeInteger(props.version) || props.version<1 || busy.value)return
 const key=JSON.stringify([props.selection.tenant,props.selection.project,props.caseId,props.version]);if(key===autoAttempt)return;autoAttempt=key;void check(false)
},{immediate:true})
onBeforeUnmount(()=>{generation++})
async function check(isManual=true):Promise<void>{
 if(!props.active || !props.accessToken || props.blocked || busy.value)return
 const seq=++generation,token=props.accessToken,tenant=props.selection.tenant,project=props.selection.project,id=props.caseId,version=props.version
 busy.value=true;latest.value=null;show.value=false;error.value='';manual.value=isManual
 try{const path=`/api/v1/tenants/${encodeURIComponent(tenant)}/projects/${encodeURIComponent(project)}/test-cases/${encodeURIComponent(id)}`;const result=await workflowRequest<CaseVersion>(token,path);if(seq!==generation || token!==props.accessToken || !props.active)return;if(!result || result.id!==id || !Number.isSafeInteger(result.version) || result.version<version || typeof result.title!=='string' || typeof result.steps!=='string' || typeof result.expected!=='string')throw Error('invalid case version');latest.value=result}
 catch(e){if(seq!==generation)return;if(e instanceof WorkflowError && [401,403].includes(e.status))emit('access-denied',e.status);else error.value='用例版本暂时无法核对，请重试。'}finally{if(seq===generation)busy.value=false}
}
</script>
<template>
  <section class="requirement-linked" aria-label="用例版本核对">
    <button type="button" class="button button-secondary" :disabled="busy || blocked" @click="check()">检查用例更新</button>
    <p v-if="busy" role="status">正在核对用例版本…</p>
    <p v-if="error" class="workspace-alert" role="status">{{error}}</p>
    <template v-if="latest">
      <p v-if="latest.version===version && manual" class="workspace-meta" role="status">核对时当前用例版本为最新。</p>
      <template v-if="latest.version>version">
        <p class="workspace-meta" role="status">已有用例第 {{latest.version}} 版；当前处理仍使用第 {{version}} 版。</p>
        <button type="button" class="button button-secondary" :disabled="busy || blocked" :aria-label="show?'收起新版用例':`查看用例第 ${latest.version} 版`" @click="show=!show">{{show?'收起新版用例':'查看新版用例'}}</button>
        <div v-if="show" class="case-version-comparison">
          <div v-if="currentCase"><strong>当前处理 · 第 {{version}} 版</strong><div><span class="workspace-meta">标题</span><p class="requirement-detail-description">{{currentCase.title}}</p></div><div><span class="workspace-meta">测试步骤</span><p class="requirement-detail-description">{{currentCase.steps}}</p></div><div><span class="workspace-meta">预期结果</span><p class="requirement-detail-description">{{currentCase.expected}}</p></div></div>
          <div><strong>新版用例 · 第 {{latest.version}} 版</strong><div><span class="workspace-meta">标题</span><p class="requirement-detail-description">{{latest.title}}</p></div><div><span class="workspace-meta">测试步骤</span><p class="requirement-detail-description">{{latest.steps}}</p></div><div><span class="workspace-meta">预期结果</span><p class="requirement-detail-description">{{latest.expected}}</p></div></div>
        </div>
      </template>
    </template>
  </section>
</template>
<style scoped>
.case-version-comparison{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,20rem),1fr));gap:16px;margin-top:12px}
.case-version-comparison>div{min-width:0;padding:12px;border:1px solid #e5eaf2;border-radius:4px}
</style>
