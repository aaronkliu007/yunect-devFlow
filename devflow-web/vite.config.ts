import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

const testBackendPort = process.env.DEVFLOW_TEST_BACKEND_PORT || '8080'
if (!/^\d{1,5}$/.test(testBackendPort) || Number(testBackendPort) < 1 || Number(testBackendPort) > 65535) throw new Error('invalid local backend port')
const backendProxy = {
  '/api': `http://127.0.0.1:${testBackendPort}`,
  '/actuator': `http://127.0.0.1:${testBackendPort}`,
}

export default defineConfig({
  optimizeDeps: process.env.DEVFLOW_VITE_NO_PREBUNDLE === 'true' ? { noDiscovery: true, include: [] } : undefined,
  plugins: [vue()],
  build: { rollupOptions: { output: { manualChunks(id) { if (id.includes('node_modules') && (id.includes('/vue/') || id.includes('/@vue/'))) return 'vue-vendor'; if (id.includes('/src/components/ProductShell.vue')) return 'product-shell'; if (['ProjectMilestones.vue','ProjectIterations.vue','ProjectReleaseVersions.vue'].some(name => id.includes(`/src/components/${name}`))) return 'project-planning'; if (id.includes('/src/components/TimeEntryPanel.vue')) return 'time-entry'; if (id.includes('/src/components/RequirementWorkspace.vue') || id.includes('/src/components/ManualDecomposition.vue')) return 'requirements'; if (id.includes('/src/components/ProjectWorkspace.vue')) return 'projects'; if (id.includes('/src/components/PersonalPortfolio.vue')) return 'personal-portfolio'; if (id.includes('/src/components/PersonalTime.vue')) return 'personal-time'; if (id.includes('/src/components/WeeklyReport.vue')) return 'weekly-report'; if (id.includes('/src/components/WorkItemWorkspace.vue')) return 'work-items'; if (id.includes('/src/components/TestManagement.vue') || id.includes('/src/components/TestPlans.vue')) return 'test-management' } } } },
  server: {
    proxy: backendProxy,
  },
  preview: {
    proxy: backendProxy,
  },
  test: {
    environment: 'jsdom',
    setupFiles: './tests/setup.ts',
    css: true,
    maxWorkers: 2,
  },
})
