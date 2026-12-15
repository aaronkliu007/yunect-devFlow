<script setup lang="ts">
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
const draftLink = ref(parseDiscussionDraftLink(window.location.hash))
let identity: UserManager | null = null
let requestController: AbortController | null = null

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
    if (identity && error instanceof AssemblyError && error.status === 401) {
      accessToken.value = ''
      await identity.removeUser()
      viewState.value = 'login'
      return
    }
    viewState.value = 'error'
  }
}

async function initialize(): Promise<void> {
  try {
    identity = createIdentityClient()
    if (identity) {
      if (window.location.pathname === '/oidc-callback') {
        await identity.signinRedirectCallback()
        let restored='';try{const saved=sessionStorage.getItem('devflow:login-work-item-link');sessionStorage.removeItem('devflow:login-work-item-link');if(saved && (parseObjectLink(saved)||parseDiscussionDraftLink(saved)))restored=saved}catch{}
        window.history.replaceState(null, '', `/${restored}`)
        draftLink.value=parseDiscussionDraftLink(restored)
      }
      const user = await identity.getUser()
      if (!user || user.expired || !user.access_token) { viewState.value = 'login'; return }
      accessToken.value = user.access_token
    }
    await load()
  } catch { viewState.value = 'error' }
}

async function login(): Promise<void> {
  loginError.value = false
  try {
    if (!identity) throw new Error('identity unavailable')
    try{if(parseObjectLink(window.location.hash)||parseDiscussionDraftLink(window.location.hash))sessionStorage.setItem('devflow:login-work-item-link',window.location.hash);else sessionStorage.removeItem('devflow:login-work-item-link')}catch{}
    await identity.signinRedirect()
  } catch { if (viewState.value === 'ready') loginError.value = true; else viewState.value = 'error' }
}

async function sessionExpired(): Promise<void> {
  accessToken.value = ''
  if (identity) {
    await identity.removeUser()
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

  <div v-else-if="viewState === 'login'" class="state-screen">
    <div class="state-card">
      <span class="brand-mark" aria-hidden="true">DF</span>
      <h1>登录 DevFlow</h1>
      <p>使用公司统一身份登录后，访问有权限的项目。</p>
      <button class="button button-primary login-button" type="button" @click="login">统一身份登录</button>
    </div>
  </div>

  <div v-if="sessionHasExpired && viewState === 'ready'" class="state-card" role="alert">
    {{ draftLink ? '登录已过期，草稿暂不可显示，请重新登录。' : '登录已过期，当前输入仍保留在页面上。重新登录会离开此页面，请先复制尚未保存的内容。' }}
    <button class="button button-primary" type="button" @click="login">重新登录</button>
  </div>
  <p v-if="loginError && viewState === 'ready'" class="workspace-alert" role="alert">无法打开登录页面，请保留草稿并稍后重试。</p>
  <DiscussionDraftView v-if="viewState === 'ready' && assembly && draftLink" :access-token="accessToken" :tenant="draftLink.tenant" :project="draftLink.project" :draft-id="draftLink.id" @session-expired="sessionExpired" @close="closeDiscussionDraft" />
  <ProductShell
    v-if="viewState === 'ready' && assembly && !draftLink"
    :product-version="assembly.productVersion"
    :modules="assembly.modules"
    :capabilities="assembly.capabilities ?? []"
    project-name="DevFlow G1 产品装配验证"
    project-identifier="devflow-g1-local-candidate"
    :access-token="accessToken"
    @session-expired="sessionExpired"
    @login-requested="login"
  />
</template>
