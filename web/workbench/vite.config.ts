import { defineConfig, loadEnv, type Plugin } from 'vite'
import vue from '@vitejs/plugin-vue'

function vitestPublicAssetPlugin(): Plugin {
  const virtualPrefix = '\0public-asset:'
  return {
    name: 'vitest-public-asset',
    enforce: 'pre',
    resolveId(id) {
      if (id.startsWith('/brand/') && id.includes('?')) {
        return virtualPrefix + id
      }
      return null
    },
    load(id) {
      if (id.startsWith(virtualPrefix)) {
        return `export default ${JSON.stringify(id.slice(virtualPrefix.length))}`
      }
      return null
    },
  }
}

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', 'SQUAD_')
  const gateway = env.SQUAD_GATEWAY_URL || 'http://127.0.0.1:18081'
  return {
  plugins: [vue(), ...(mode === 'test' ? [vitestPublicAssetPlugin()] : [])],
  server: {
    host: '127.0.0.1',
    port: 5173,
    proxy: {
      '/admin': { target: gateway, changeOrigin: true, secure: false },
      '/runtime': { target: gateway, changeOrigin: true, secure: false },
      '/gateway': { target: gateway, changeOrigin: true, secure: false },
    },
  },
  }
})
