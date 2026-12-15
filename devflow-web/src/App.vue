<script setup lang="ts">
import FlowMark from './components/FlowMark.vue'
import {parseObjectLink} from './objectLink'
import {parseDiscussionDraftLink} from './discussionDraftLink'
import { defineAsyncComponent, onBeforeUnmount, onMounted, ref } from 'vue'
import { AssemblyError, loadAssemblyStatus } from './api/assembly'
import ProductShell from './components/ProductShell.vue'
const DiscussionDraftView=defineAsyncComponent(()=>import('./components/DiscussionDraftView.vue'))
import type { AssemblyStatus } from './types'
import { createIdentityClient } from './auth'
import type { UserManager } from 'oidc-client-ts'

type ViewState = 'loading' | 'ready' | 'error' | 'login'

const viewState = ref<ViewState>('loading')
const assembly = ref<AssemblyStatus | null>(null)
const accessToken = ref('')
const sessionHasExpired = ref(false)
const loginError = ref(false)
const localEnabled = import.meta.env.VITE_LOCAL_AUTH !== 'false'
const authMethod = ref<'local' | 'oidc' | null>(null)
const identityAvailable = ref(false)
const localUsername = ref('')
const localPassword = ref('')
const localBusy = ref(false)
const localError = ref('')
const localNotice = ref('')
const draftLink = ref(parseDiscussionDraftLink(window.location.hash))
let identity: UserManager | null = null
let requestController: AbortController | null = null

function forgetIdentity():void {
  if(identity)try{void identity.removeUser().catch(()=>{/* Local login must remain available. */})}catch{/* Local login must remain available. */}
}

async function getIdentityUser():Promise<Awaited<ReturnType<UserManager['getUser']>>> {
  if(!identity)return null
  if(!localEnabled)return identity.getUser()
  let timer:ReturnType<typeof setTimeout>|undefined
  try{return await Promise.race([identity.getUser(),new Promise<null>(resolve=>{timer=setTimeout(()=>resolve(null),1500)})])}
  finally{if(timer!==undefined)clearTimeout(timer)}
}

async function completeIdentityCallback():Promise<void> {
  if(!identity)throw new Error('identity unavailable')
  if(!localEnabled){await identity.signinRedirectCallback();return}
  let timer:ReturnType<typeof setTimeout>|undefined
  try{await Promise.race([identity.signinRedirectCallback(),new Promise<never>((_,reject)=>{timer=setTimeout(()=>reject(new Error('identity timeout')),10000)})])}
  finally{if(timer!==undefined)clearTimeout(timer)}
}

function restoreLoginLink():void {
  let restored='';try{const saved=sessionStorage.getItem('devflow:login-work-item-link');sessionStorage.removeItem('devflow:login-work-item-link');if(saved && (parseObjectLink(saved)||parseDiscussionDraftLink(saved)))restored=saved}catch{}
  window.history.replaceState(null,'',`/${restored}`)
  draftLink.value=parseDiscussionDraftLink(restored)
}

async function loadLocalIdentity(token:string):Promise<void> {
  try {
    sessionStorage.removeItem('devflow:local-identity')
    const response=await fetch('/api/local-auth/me',{headers:{Authorization:`Bearer ${token}`},cache:'no-store',signal:AbortSignal.timeout(3000)})
    if(!response.ok)return
    const value=await response.json() as {issuer?:unknown;subject?:unknown}
    if(accessToken.value===token && sessionStorage.getItem('devflow:local-token')===token && value.issuer==='https://devflow.local.invalid'
      && typeof value.subject==='string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value.subject))
      sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer:value.issuer,subject:value.subject}))
  } catch { /* Core work remains available if recovery identity is temporarily unavailable. */ }
}

async function load(): Promise<void> {
  requestController?.abort()
  requestController = new AbortController()
  viewState.value = 'loading'
  try {
    assembly.value = await loadAssemblyStatus(requestController.signal, accessToken.value || undefined)
    viewState.value = 'ready'
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') return
    assembly.value = null
    if ((identity || localEnabled) && error instanceof AssemblyError && error.status === 401) {
      accessToken.value = ''
      if (authMethod.value === 'oidc') { forgetIdentity();if(localEnabled)sessionStorage.setItem('devflow:auth-choice','local') }
      if (authMethod.value === 'local') { sessionStorage.removeItem('devflow:local-token');sessionStorage.removeItem('devflow:local-identity') }
      viewState.value = 'login'
      return
    }
    viewState.value = 'error'
  }
}

async function initialize(): Promise<void> {
  try { identity = createIdentityClient(); identityAvailable.value = !!identity }
  catch { identity = null; identityAvailable.value = false }
  try {
    if (window.location.pathname === '/oidc-callback') {
      if (!identity) { restoreLoginLink();if(localEnabled){viewState.value='login';localError.value='统一身份登录不可用，请使用本地账号登录。'}else viewState.value='error';return }
      await completeIdentityCallback()
      restoreLoginLink()
      const user=await getIdentityUser()
      if (!user || user.expired || !user.access_token) { viewState.value = 'login'; return }
      sessionStorage.removeItem('devflow:local-token');sessionStorage.removeItem('devflow:local-identity')
      sessionStorage.setItem('devflow:auth-choice','oidc');authMethod.value='oidc';accessToken.value=user.access_token
    } else {
      const localToken=localEnabled ? sessionStorage.getItem('devflow:local-token') : null
      if (localToken) { sessionStorage.setItem('devflow:auth-choice','local');authMethod.value='local';accessToken.value=localToken;await loadLocalIdentity(localToken) }
      else if (localEnabled && sessionStorage.getItem('devflow:auth-choice')==='local') { viewState.value='login';return }
      else if (identity) {
        let user;try{user=await getIdentityUser()}catch{user=null}
        if (!user || user.expired || !user.access_token) { viewState.value = 'login'; return }
        authMethod.value='oidc';accessToken.value=user.access_token
      } else if (localEnabled) { viewState.value='login';return }
    }
    await load()
  } catch { if(localEnabled){if(window.location.pathname==='/oidc-callback')restoreLoginLink();sessionStorage.setItem('devflow:auth-choice','local');viewState.value='login';localError.value='统一身份登录暂不可用，请使用本地账号登录。'}else viewState.value='error' }
}

async function login(): Promise<void> {
  loginError.value = false
  if (authMethod.value === 'local') { sessionHasExpired.value = false; viewState.value = 'login'; return }
  try {
    if (!identity) throw new Error('identity unavailable')
    try{if(parseObjectLink(window.location.hash)||parseDiscussionDraftLink(window.location.hash))sessionStorage.setItem('devflow:login-work-item-link',window.location.hash);else sessionStorage.removeItem('devflow:login-work-item-link')}catch{}
    await identity.signinRedirect()
  } catch { if (viewState.value === 'ready') loginError.value = true; else if(localEnabled){viewState.value='login';localError.value='统一身份暂不可用，请重试或使用本地账号登录。'}else viewState.value = 'error' }
}

async function localLogin(): Promise<void> {
  if (localBusy.value) return
  localBusy.value = true; localError.value = ''; localNotice.value = ''
  try {
    const response = await fetch('/api/local-auth/login', { method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify({username:localUsername.value,password:localPassword.value}) })
    if (!response.ok) throw new Error('login failed')
    const payload = await response.json() as { token?: unknown }
    if (typeof payload.token !== 'string' || !/^[A-Za-z0-9_-]{43}$/.test(payload.token)) throw new Error('invalid session')
    forgetIdentity()
    sessionStorage.setItem('devflow:auth-choice','local');authMethod.value='local';accessToken.value = payload.token
    sessionStorage.setItem('devflow:local-token',payload.token)
    await loadLocalIdentity(payload.token)
    localPassword.value = ''
    await load()
  } catch { localPassword.value = ''; localError.value = '登录失败，请检查账号和密码后重试。' }
  finally { localBusy.value = false }
}

function passwordChanged(): void { sessionStorage.removeItem('devflow:local-token');sessionStorage.removeItem('devflow:local-identity');accessToken.value='';localPassword.value='';localError.value='';localNotice.value='密码已修改，请重新登录。';viewState.value='login' }

async function localLogout(): Promise<void> {
  localError.value = ''
  try {
    const response=await fetch('/api/local-auth/logout',{method:'POST',headers:{Authorization:`Bearer ${accessToken.value}`}})
    if (!response.ok && response.status !== 401) throw new Error('logout failed')
    sessionStorage.removeItem('devflow:local-token');sessionStorage.removeItem('devflow:local-identity'); accessToken.value = ''; window.history.replaceState(null,'',`${window.location.pathname}${window.location.search}#/my-work`); draftLink.value=null; viewState.value = 'login'
  } catch { localError.value = '退出失败，请重试。' }
}

async function sessionExpired(): Promise<void> {
  accessToken.value = ''
  if (authMethod.value === 'local') { sessionStorage.removeItem('devflow:local-token');sessionStorage.removeItem('devflow:local-identity'); sessionHasExpired.value = true; return }
  if (identity) {
    forgetIdentity()
    if(localEnabled)sessionStorage.setItem('devflow:auth-choice','local')
    sessionHasExpired.value = true
  } else { viewState.value = 'error' }
}

function onHashChange():void{draftLink.value=parseDiscussionDraftLink(window.location.hash)}
function closeDiscussionDraft():void{window.location.hash='/work-items'}
onMounted(()=>{window.addEventListener('hashchange',onHashChange);void initialize()})
onBeforeUnmount(() => {requestController?.abort();window.removeEventListener('hashchange',onHashChange)})
</script>

<template>
  <div v-if="viewState === 'loading'" class="state-screen" aria-live="polite">
    <div class="state-card">
      <span class="loading-mark" aria-hidden="true"></span>
      <p>正在加载工作空间…</p>
    </div>
  </div>

  <div v-else-if="viewState === 'error'" class="state-screen">
    <div class="state-card state-error" role="alert">
      <span class="state-symbol" aria-hidden="true">!</span>
      <h1>暂时无法加载工作空间</h1>
      <p>请检查网络连接，或稍后重新加载。</p>
      <button class="button button-primary" type="button" @click="load">重新加载</button>
    </div>
  </div>

  <div v-else-if="viewState === 'login'" class="state-screen login-screen">
    <div class="state-card">
      <FlowMark />
      <h1>登录 DevFlow</h1>
      <form v-if="localEnabled" class="local-login-form" @submit.prevent="localLogin">
        <label for="local-username">账号</label>
        <input id="local-username" v-model="localUsername" autocomplete="username" required />
        <label for="local-password">密码</label>
        <input id="local-password" v-model="localPassword" type="password" autocomplete="current-password" required />
        <p v-if="localError" class="local-login-error" role="alert">{{ localError }}</p>
        <p v-if="localNotice" role="status">{{ localNotice }}</p>
        <button class="button button-primary login-button" type="submit" :disabled="localBusy">{{ localBusy ? '登录中…' : '登录' }}</button>
      </form>
      <button v-if="identityAvailable" class="button button-secondary login-button" type="button" :disabled="localBusy" @click="authMethod='oidc'; login()">统一身份登录</button>
    </div>
  </div>

  <div v-if="sessionHasExpired && viewState === 'ready'" class="state-card" role="alert">
    {{ draftLink ? '登录已过期，草稿暂不可显示，请重新登录。' : '登录已过期，当前输入仍保留在页面上。重新登录会离开此页面，请先复制尚未保存的内容。' }}
    <button class="button button-primary" type="button" @click="login">重新登录</button>
  </div>
  <p v-if="loginError && viewState === 'ready'" class="workspace-alert" role="alert">无法打开登录页面，请保留草稿并稍后重试。</p>
  <p v-if="localError && viewState === 'ready'" class="workspace-alert" role="alert">{{ localError }}</p>
  <DiscussionDraftView v-if="viewState === 'ready' && assembly && draftLink" :access-token="accessToken" :tenant="draftLink.tenant" :project="draftLink.project" :draft-id="draftLink.id" @session-expired="sessionExpired" @close="closeDiscussionDraft" />
  <ProductShell
    v-if="viewState === 'ready' && assembly && !draftLink"
    :product-version="assembly.productVersion"
    :modules="assembly.modules"
    :capabilities="assembly.capabilities ?? []"
    project-name="DevFlow G1 产品装配验证"
    project-identifier="devflow-g1-local-candidate"
    :access-token="accessToken"
    :show-logout="authMethod === 'local'"
    @session-expired="sessionExpired"
    @login-requested="login"
    @logout-requested="localLogout"
    @password-changed="passwordChanged"
  />
</template>
