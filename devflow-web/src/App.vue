<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { loadAssemblyStatus } from './api/assembly'
import ProductShell from './components/ProductShell.vue'
import type { AssemblyStatus } from './types'

type ViewState = 'loading' | 'ready' | 'error'

const viewState = ref<ViewState>('loading')
const assembly = ref<AssemblyStatus | null>(null)
let requestController: AbortController | null = null

async function load(): Promise<void> {
  requestController?.abort()
  requestController = new AbortController()
  viewState.value = 'loading'
  try {
    assembly.value = await loadAssemblyStatus(requestController.signal)
    viewState.value = 'ready'
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') return
    assembly.value = null
    viewState.value = 'error'
  }
}

onMounted(load)
onBeforeUnmount(() => requestController?.abort())
</script>

<template>
  <div v-if="viewState === 'loading'" class="state-screen" aria-live="polite">
    <div class="state-card">
      <span class="loading-mark" aria-hidden="true"></span>
      <p>正在读取产品装配状态…</p>
    </div>
  </div>

  <div v-else-if="viewState === 'error'" class="state-screen">
    <div class="state-card state-error" role="alert">
      <span class="state-symbol" aria-hidden="true">!</span>
      <h1>暂时无法读取产品装配状态</h1>
      <p>请确认 DevFlow 后端已经启动，或稍后重新加载。页面不会使用模拟数据替代真实结果。</p>
      <button class="button button-primary" type="button" @click="load">重新加载</button>
    </div>
  </div>

  <ProductShell
    v-else-if="assembly"
    :product-version="assembly.productVersion"
    :modules="assembly.modules"
    project-name="DevFlow G1 产品装配验证"
    project-identifier="devflow-g1-local-candidate"
  />
</template>
