import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// Vitest tái sử dụng @vitejs/plugin-react để transform JSX/TSX. Test chạy trên jsdom,
// mock fetch/network nên không chạm backend. Tách khỏi vite.config.ts để không ảnh hưởng build.
export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test-setup.ts'],
    include: ['src/__tests__/**/*.test.{ts,tsx}'],
  },
})
