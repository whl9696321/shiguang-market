import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

const apiTarget = process.env.VITE_API_TARGET || 'http://127.0.0.1:3000'
const proxy = {
  '/api': apiTarget,
  '/uploads': apiTarget
}

export default defineConfig({
  plugins: [vue()],
  // allowedHosts: true —— 允许通过局域网 IP 或内网穿透/隧道域名访问（默认只放行 localhost 和 IP）
  server: { port: 5173, proxy, allowedHosts: true },
  preview: { port: 4173, proxy, allowedHosts: true },
  build: {
    chunkSizeWarningLimit: 800,
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (!id.includes('node_modules')) return
          if (/node_modules[\\/]echarts/.test(id)) return 'echarts'
          if (/node_modules[\\/](element-plus|@element-plus)/.test(id)) return 'element'
          if (/node_modules[\\/](vue|vue-router|pinia|@vue|axios)/.test(id)) return 'vendor'
        }
      }
    }
  }
})
