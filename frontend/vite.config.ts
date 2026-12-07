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
      // Set just under what the suite measured when it was introduced
      // (statements 43.5%, branches 40.8%, functions 37.5%, lines 45.0%) so
      // coverage can't silently drop. Raise these as untested areas (profile,
      // addresses, classes, home, large admin pages) get tests; aim for ~60%
      // next and ~75% on lines/statements longer term.
      thresholds: {
        statements: 43,
        branches: 40,
        functions: 37,
        lines: 44,
      },
    },
  },
})
