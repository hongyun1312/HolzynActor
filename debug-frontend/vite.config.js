import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

// HolzynActor 调试前端 Vite 配置。
// - dev 端口 5175（与主前端 5174 隔离）；/api 代理到后端
// 后端地址：默认 18080（与 backend application.yml server.port 同源， 由 8080 迁移）；
//   需要临时改端口时设 HOLZYN_ACTOR_BACKEND_URL
// - base './'：构建产物可部署到任意子路径（jar 内 static/debug/，经后端 /debug 转发）
// - hash 路由（index.html 内跳转不依赖后端路由转发）
// - @persona：11 维档案的表单模型只有一份实现，构建期直接从主前端解析；两个工程同仓，
//   因此不发包。dev 下跨工程读文件需要显式放行上一级目录。
const backend = process.env.HOLZYN_ACTOR_BACKEND_URL || 'http://localhost:18080'
const mainSrcSharedDir = fileURLToPath(new URL('../frontend/src/shared', import.meta.url))
const mainSrcDir = fileURLToPath(new URL('../frontend/src', import.meta.url))
const personaDir = fileURLToPath(new URL('../frontend/src/features/character', import.meta.url))

export default defineConfig({
  plugins: [vue()],
  base: './',
  resolve: {
    alias: {
      '@persona': personaDir,
      '@shared': mainSrcSharedDir,
      '@': mainSrcDir
    }
  },
  server: {
    port: 5175,
    fs: {
      allow: ['..']
    },
    proxy: {
      '/api': { target: backend, changeOrigin: true }
    }
  }
})
