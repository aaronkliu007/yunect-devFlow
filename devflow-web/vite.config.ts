import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

const backendProxy = {
  '/api': 'http://localhost:8080',
  '/actuator': 'http://localhost:8080',
}

export default defineConfig({
  plugins: [vue()],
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
  },
})
