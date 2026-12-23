import { fileURLToPath } from 'node:url'
import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import catalog from './public/catalog.json' with { type: 'json' }

const envDir = fileURLToPath(new URL('../', import.meta.url))

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, envDir, 'API_PROXY_')
  return {
    envDir,
    // Start the widest home row before the full catalog request completes.
    define: {
      'import.meta.env.HOME_ISBNS': JSON.stringify(catalog.slice(0, 6).map((book) => book.isbn)),
    },
    plugins: [react(), tailwindcss()],
    server: {
      port: 5173,
      strictPort: true,
      proxy: {
        '/api': { target: env.API_PROXY_TARGET || 'http://127.0.0.1:8081', changeOrigin: true },
      },
    },
  }
})
