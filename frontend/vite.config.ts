/// <reference types="vitest/config" />
import path from 'path'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: {
      '@': path.resolve(import.meta.dirname, './src'),
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: [path.resolve(import.meta.dirname, 'src/test/setup.ts')],
    include: ['src/**/*.test.{ts,tsx}'],
    // Styles are irrelevant to behaviour tests; skip processing them.
    css: false,
    // Same-origin API like production (nginx proxies /api). Pinned so a local,
    // git-ignored .env.local can't make local runs differ from CI.
    env: { VITE_API_BASE_URL: '' },
    restoreMocks: true,
    unstubEnvs: true,
    unstubGlobals: true,
    coverage: {
      provider: 'v8',
      include: ['src/**/*.{ts,tsx}'],
      exclude: [
        'src/**/*.test.{ts,tsx}',
        'src/test/**',
        'src/main.tsx',
        'src/vite-env.d.ts',
        'src/**/*.d.ts',
        // Type-only modules
        'src/features/learning-student/types.ts',
        'src/features/learning-admin/types.ts',
        // Dead code: not imported anywhere (see TESTING_PLAN.md §6)
        'src/features/learning-student/components/StudentLayout.tsx',
      ],
      reporter: ['text-summary', 'html', 'lcov', 'json-summary'],
      reportsDirectory: './coverage',
    },
  },
})
