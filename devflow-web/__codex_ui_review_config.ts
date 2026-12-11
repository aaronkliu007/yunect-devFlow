import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
export default defineConfig({ plugins: [vue()], cacheDir: './.codex-ui-review-cache', optimizeDeps: { noDiscovery: true, include: [] } })
