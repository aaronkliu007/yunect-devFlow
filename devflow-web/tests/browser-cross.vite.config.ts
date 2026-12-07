import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import fs from 'node:fs'
const key = process.env.MSGFLOW_CROSS_KEYSTORE
const backend = process.env.DEVFLOW_TEST_ORIGIN
const host = process.env.MSGFLOW_CROSS_HOST
if (!key || !backend || !host) throw new Error('Missing browser test settings')
export default defineConfig({
  plugins: [vue()],
  cacheDir: 'build/browser-cross-vite-cache',
  server: { host, port: 5188, strictPort: true,
    https: { pfx: fs.readFileSync(key), passphrase: 'temporary-test-password' },
    proxy: { '/api': backend, '/actuator': backend } },
  optimizeDeps: { noDiscovery: true, include: [] },
})
