import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  base: './', // the demo may be hosted under any path
  server: { port: 5173, proxy: { '/api': 'http://127.0.0.1:7070' } },
})
