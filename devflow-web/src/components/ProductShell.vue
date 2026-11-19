<script setup lang="ts">
import { computed, ref } from 'vue'
import AiWorkspace from './AiWorkspace.vue'
import WorkItemWorkspace from './WorkItemWorkspace.vue'
import ProjectWorkspace from './ProjectWorkspace.vue'
import RequirementWorkspace from './RequirementWorkspace.vue'
import type { ProjectSelection } from '../types'

interface Props {
  productVersion: string
  modules: string[]
  projectName: string
  projectIdentifier: string
  accessToken?: string
  capabilities?: string[]
}

interface NavigationItem {
  id: string
  label: string
  marker: string
  active?: boolean
}

const props = defineProps<Props>()
const emit = defineEmits<{ 'session-expired': [] }>()

const moduleSet = computed(() => new Set(props.modules))
const hasProject = computed(() => moduleSet.value.has('project'))
const hasProjectApi = computed(() => hasProject.value && (props.capabilities ?? []).includes('project-directory'))
const hasRequirementApi = computed(() => moduleSet.value.has('requirement') && (props.capabilities ?? []).includes('requirement-api'))
const selectedProject = ref<ProjectSelection | null>(null)
const aiWorkspace = ref<InstanceType<typeof AiWorkspace> | null>(null)
const workItemWorkspace = ref<InstanceType<typeof WorkItemWorkspace> | null>(null)
const requirementWorkspace = ref<InstanceType<typeof RequirementWorkspace> | null>(null)
const canSwitchProject = (): boolean => (aiWorkspace.value?.canSwitchProject() ?? true) && (workItemWorkspace.value?.canSwitchProject() ?? true) && (requirementWorkspace.value?.canSwitchProject() ?? true)
const hasWorkItem = computed(() => moduleSet.value.has('work-item'))
const hasWorkItemApi = computed(() => hasWorkItem.value && (props.capabilities ?? []).includes('work-item-api'))
const hasAiCopilot = computed(() => moduleSet.value.has('ai-copilot') || (moduleSet.value.has('ai-runtime') && (props.capabilities ?? []).includes('ai-workflow')))

const foundationModuleIds = new Set(['module-management', 'security', 'tenant'])
const foundationCount = computed(() => props.modules.filter((id) => foundationModuleIds.has(id)).length)
const businessCount = computed(() => props.modules.filter((id) => !foundationModuleIds.has(id)).length)

const navigationItems = computed<NavigationItem[]>(() => {
  const items: NavigationItem[] = [
    { id: 'overview', label: '总览', marker: '览', active: true },
  ]
  if (hasProjectApi.value) items.push({ id: 'project', label: '项目', marker: '项' })
  if (hasRequirementApi.value) items.push({ id: 'requirement', label: '需求', marker: '需' })
  if (hasWorkItemApi.value) items.push({ id: 'work-item', label: '工作项', marker: '工' })
  if (hasAiCopilot.value) items.push({ id: 'ai-copilot', label: 'AI 协作', marker: 'AI' })
  items.push({ id: 'capacity', label: '装配状态', marker: '配' })
  return items
})

const moduleDescriptions: Record<string, string> = {
  'module-management': '控制基础模块与业务模块的装配边界',
  security: '提供可信主体契约与默认拒绝边界',
  tenant: '管理租户注册状态与独立数据所有权',
  project: '提供项目目录和项目级授权契约',
  'work-item': '通过项目公开端口创建和管理工作项',
  'ai-copilot': '提供有来源、可预览、需确认的研发协作建议',
  'ai-runtime': '需求检查、验收标准和任务拆分建议',
    requirement: '项目需求的创建、维护及版本记录',
}

function moduleName(id: string): string {
  return {
    'module-management': '模块管理',
    security: '安全上下文',
    tenant: '租户注册',
    project: '项目协作',
    'work-item': '工作项',
    'ai-copilot': 'AI 协作',
    'ai-runtime': 'AI 协作',
    requirement: '需求管理',
  }[id] ?? id
}
</script>

<template>
  <div class="product-shell">
    <a class="skip-link" href="#main-content">跳到主要内容</a>

    <header class="global-header">
      <a class="brand" href="#" aria-label="DevFlow 首页">
        <span class="brand-mark" aria-hidden="true">DF</span>
        <span class="brand-copy">
          <strong>DevFlow</strong>
          <small>研发协作平台</small>
        </span>
      </a>
      <nav class="global-nav" aria-label="全局导航">
        <a href="#">首页</a>
        <a href="#">我的工作</a>
        <a class="is-current" href="#">项目</a>
      </nav>
      <div class="global-tools">
        <a v-if="hasAiCopilot" class="ai-trigger" href="#ai-workspace" aria-label="唤起 AI 协作">
          <span aria-hidden="true">✦</span> AI 协作
        </a>
        <label class="search-box">
          <span aria-hidden="true">⌕</span>
          <span class="sr-only">全局搜索</span>
          <input type="search" placeholder="搜索项目或工作项" />
        </label>
        <button class="icon-button" type="button" aria-label="帮助">?</button>
        <button class="avatar" type="button" aria-label="当前用户">研</button>
      </div>
    </header>

    <section class="project-context" aria-labelledby="project-name">
      <div class="project-heading">
        <div class="eyebrow"><span class="status-dot"></span> G1 本地候选环境</div>
        <h1 id="project-name">{{ selectedProject?.name ?? projectName }}</h1>
        <code>{{ selectedProject?.project ?? projectIdentifier }}</code>
      </div>
      <div class="project-actions">
        <a v-if="hasWorkItemApi && (!selectedProject?.permissions || selectedProject.permissions.includes('CREATE_WORK_ITEM'))" class="button button-primary" href="#work-item-workspace">
          <span aria-hidden="true">＋</span> 新建工作项
        </a>
        <a class="button button-secondary" href="#assembly-modules">查看装配状态</a>
      </div>
    </section>

    <div class="workspace">
      <aside class="side-navigation">
        <p class="side-label">项目协作</p>
        <nav aria-label="项目导航">
          <a
            v-for="item in navigationItems"
            :key="item.id"
            :class="{ active: item.active }"
            :href="item.id === 'ai-copilot' ? '#ai-workspace' : item.id === 'work-item' ? '#work-item-workspace' : item.id === 'project' ? '#project-workspace' : item.id === 'requirement' ? '#requirement-workspace' : '#'"
          >
            <span class="nav-marker" aria-hidden="true">{{ item.marker }}</span>
            <span>{{ item.label }}</span>
          </a>
        </nav>
        <div class="side-footnote">
          <span>产品版本</span>
          <strong>{{ productVersion }}</strong>
        </div>
      </aside>

      <main id="main-content" class="main-content">
        <section class="page-heading">
          <div>
            <p class="eyebrow">产品基础验证</p>
            <h2>G1 装配总览</h2>
            <p>这里只展示后端实际返回的模块，不用静态菜单掩盖尚未具备的能力。</p>
          </div>
          <span class="health-badge"><span></span> 装配正常</span>
        </section>

        <section class="metrics" aria-label="装配指标">
          <article>
            <span>已装配模块</span>
            <strong>{{ modules.length }}</strong>
            <small>由组合根实时返回</small>
          </article>
          <article>
            <span>基础模块</span>
            <strong>{{ foundationCount }}</strong>
            <small>不可在产品清单中关闭</small>
          </article>
          <article>
            <span>业务模块</span>
            <strong>{{ businessCount }}</strong>
            <small>按公开依赖受控插拔</small>
          </article>
        </section>

        <section id="assembly-modules" class="content-panel">
          <div class="section-heading">
            <div>
              <h3>已装配能力</h3>
              <p>每个模块只通过公开契约协作，数据仍由所属模块管理。</p>
            </div>
            <span class="count-chip">{{ modules.length }} 个模块</span>
          </div>

          <div class="module-grid">
            <article v-for="moduleId in modules" :key="moduleId" class="module-card">
              <div class="module-icon" aria-hidden="true">{{ moduleName(moduleId).slice(0, 1) }}</div>
              <div>
                <div class="module-card-title">
                  <h4>{{ moduleName(moduleId) }}</h4>
                  <span :class="foundationModuleIds.has(moduleId) ? 'foundation' : 'business'">
                    {{ foundationModuleIds.has(moduleId) ? '基础' : '业务' }}
                  </span>
                </div>
                <p>{{ moduleDescriptions[moduleId] ?? '已由产品装配清单启用' }}</p>
                <code>{{ moduleId }}</code>
              </div>
            </article>
          </div>

          <div v-if="businessCount === 0" class="empty-state">
            <div class="empty-icon" aria-hidden="true">◇</div>
            <h4>尚未装配业务模块</h4>
            <p>基础能力已经就绪；启用业务模块后，相应导航和操作才会在这里出现。</p>
          </div>
        </section>

        <section class="content-panel next-step-panel">
          <div>
            <span class="panel-kicker">当前边界</span>
            <h3>{{ hasWorkItem ? '工作项能力已装配' : '当前装配未启用工作项模块' }}</h3>
            <p v-if="hasWorkItemApi">工作项支持项目权限校验、持久化、基本状态流转和负责人分派。</p>
            <p v-else-if="hasWorkItem">工作项模块已装配，业务接口尚未启用。</p>
            <p v-else>因此页面不会显示“新建工作项”入口，避免给用户造成能力已经可用的误解。</p>
          </div>
          <a href="#assembly-modules">查看模块证据 <span aria-hidden="true">→</span></a>
        </section>
        <ProjectWorkspace v-if="hasProjectApi" :access-token="accessToken ?? ''" :allow-selection="canSwitchProject" @select="selectedProject = $event" @session-expired="emit('session-expired')" />
        <RequirementWorkspace v-if="hasRequirementApi" ref="requirementWorkspace" :access-token="accessToken ?? ''" :selection="selectedProject" :manual-decomposition-enabled="hasWorkItemApi && (capabilities ?? []).includes('requirement-work-item-link')" @session-expired="emit('session-expired')" @tasks-may-have-changed="workItemWorkspace?.notifyExternalTasks($event)" />
        <WorkItemWorkspace v-if="hasWorkItemApi" ref="workItemWorkspace" :access-token="accessToken ?? ''" :selection="selectedProject" :requirement-links-enabled="(capabilities ?? []).includes('requirement-work-item-link')" :time-enabled="(capabilities ?? []).includes('time-entry-api')" @session-expired="emit('session-expired')" />
        <AiWorkspace v-if="hasAiCopilot" ref="aiWorkspace" :access-token="accessToken ?? ''" :selection="selectedProject" @session-expired="emit('session-expired')" />
      </main>
    </div>

    <nav class="mobile-navigation" aria-label="移动端主导航">
      <a
        v-for="item in navigationItems.slice(0, 4)"
        :key="item.id"
        :class="{ active: item.active }"
        :href="item.id === 'ai-copilot' ? '#ai-workspace' : item.id === 'work-item' ? '#work-item-workspace' : item.id === 'project' ? '#project-workspace' : item.id === 'requirement' ? '#requirement-workspace' : '#'"
      >
        <span aria-hidden="true">{{ item.marker }}</span>
        <small>{{ item.label }}</small>
      </a>
    </nav>
  </div>
</template>
