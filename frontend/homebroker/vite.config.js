import { fileURLToPath, URL } from 'node:url'

import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'
import tailwindcss from '@tailwindcss/vite'

const BACKEND_URL = 'http://127.0.0.1:8080'

const proxyCompartilhado = {
  target: BACKEND_URL,
  changeOrigin: true,
  secure: false,
  bypass: (req) => (req.headers.accept?.includes('text/html') ? '/index.html' : undefined),
}

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    tailwindcss(),
    vue(),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: BACKEND_URL,
        changeOrigin: true,
        secure: false,
      },
      '/ordens': proxyCompartilhado,
      '/mercado': proxyCompartilhado,
      '/ws': {
        target: BACKEND_URL,
        ws: true,
      },
    },
  },
})
