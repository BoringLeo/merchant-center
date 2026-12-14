import { fileURLToPath } from 'node:url'
import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

const projectDir = fileURLToPath(new URL('.', import.meta.url))
const sites = {
  h5: { port: 5173, api: 'http://127.0.0.1:8181', route: '^/(api/|auth/|health$)' },
  admin: { port: 5174, api: 'http://127.0.0.1:8182', route: '^/(api/admin/|health$)' },
}

export default defineConfig(({ mode }) => {
  if (mode !== 'h5' && mode !== 'admin') throw new Error('请选择 h5 或 admin 站点')
  const site = sites[mode]
  const prefix = mode.toUpperCase()
  const env = loadEnv(mode, projectDir, prefix + '_')
  const port = Number(env[prefix + '_WEB_PORT'] || site.port)
  if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error(prefix + '_WEB_PORT 端口配置无效')
  return {
    root: fileURLToPath(new URL('./' + mode, import.meta.url)),
    cacheDir: '../node_modules/.vite/' + mode,
    plugins: [vue()],
    server: {
      host: '127.0.0.1',
      port,
      strictPort: true,
      proxy: {
        [site.route]: {
          target: env[prefix + '_API_TARGET'] || site.api,
          changeOrigin: false,
        },
      },
    },
    build: {
      outDir: '../dist/' + mode,
      emptyOutDir: true,
    },
  }
})
